// Общий модуль Android + Desktop.
//
//   commonMain    — чистый Kotlin: движки игр, модели, DSP-математика, темы, общий UI, expect-объявления
//   jvmSharedMain — JVM-код, одинаковый для Android и Desktop (java.*, org.json, сокеты, сетевые клиенты)
//   androidMain   — actual-реализации поверх Android API
//   desktopMain   — actual-реализации Desktop (JVM)
//
// Android-приложение (:app) и десктоп (:desktopApp) подключают этот модуль и работают на одном коде.
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Нативный аудиомост Desktop (ALSA на Linux, WASAPI на Windows): собирается из shared/src/native/cpp
// и попадает в ресурсы desktopMain как natives/<платформа>/libbaka_audio.
val nativeAudioOutputDir = layout.buildDirectory.dir("nativeAudio")
val hostOs = org.gradle.internal.os.OperatingSystem.current()
val hostArch = System.getProperty("os.arch").lowercase()
val isArm64 = hostArch.contains("aarch64") || hostArch.contains("arm64")

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    // Новый KMP-плагин Android-библиотеки (AGP 9+): один вариант, тесты включаются явно
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    android {
        namespace = "com.myplayer.app.shared"
        compileSdk {
            version = release(37)
        }
        minSdk = 26
        // Unit-тесты общего кода на Android-таргете (source set — androidHostTest)
        withHostTestBuilder {}
        // Ресурсы библиотеки (drawable/raw): ими пользуется общий код, а на Desktop они попадают в classpath
        androidResources {
            enable = true
        }
        compilerOptions {
            // Тот же байткод-таргет, что и у :app (Java 11): Android-приложение ничего не замечает
            jvmTarget.set(JvmTarget.JVM_11)
            // expect/actual-объекты (стриминги) — флаг убирает предупреждение об их Beta-статусе
            freeCompilerArgs.add("-Xexpect-actual-classes")
        }
    }
    jvm("desktop") {
        compilations.all {
            compileTaskProvider.configure {
                compilerOptions {
                    jvmTarget.set(JvmTarget.JVM_11)
                    freeCompilerArgs.add("-Xexpect-actual-classes")
                }
            }
        }
    }
    jvmToolchain(21)

    // Иерархия source set'ов: между common и таргетами лежит «общий JVM» (jvmSharedMain/jvmSharedTest) —
    // его видят и androidMain, и desktopMain. Туда идёт JVM-код: org.json, сокеты, сетевые клиенты.
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("jvmShared") {
                withAndroidTarget()
                withJvm()
            }
        }
    }
    // Таргет нового AGP-плагина создаётся позже шаблона и в группу не попадает — связываем явно
    sourceSets {
        getByName("androidMain").dependsOn(getByName("jvmSharedMain"))
        getByName("androidHostTest").dependsOn(getByName("jvmSharedTest"))
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.material.icons.extended)
            implementation(libs.compose.animation)
            implementation(libs.compose.ui)
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        getByName("jvmSharedMain").dependencies {
            // org.json: на Android классы предоставляет сама система, на Desktop — артефакт Maven
            compileOnly(libs.org.json)
        }
        getByName("jvmSharedTest").dependencies {
            implementation(libs.org.json)
        }
        androidMain.dependencies {
            // Те же версии Jetpack Compose, что и в :app (BOM), — без неявных обновлений
            api(project.dependencies.platform(libs.androidx.compose.bom))
            // Зависимости перенесённого общего кода и WebView-клиентов — те же версии, что в :app
            implementation("io.coil-kt:coil-compose:2.7.0")
            implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
            implementation("androidx.datastore:datastore-preferences:1.1.1")
        }
        getByName("desktopTest").dependencies {
            runtimeOnly(compose.desktop.currentOs)
        }
        getByName("desktopMain").dependencies {
            implementation(libs.org.json)
            // На Desktop роль Android API играет модуль совместимости
            implementation(project(":androidCompat"))
            // Декодер аудио: FFmpeg через JavaCPP (сборка без GPL-компонентов). Тянутся только
            // нативные библиотеки текущей платформы — классификатор выбирается по ОС сборки.
            val ffmpegClassifier = when {
                hostOs.isWindows -> if (isArm64) "windows-arm64" else "windows-x86_64"
                hostOs.isMacOsX -> if (isArm64) "macosx-arm64" else "macosx-x86_64"
                else -> if (isArm64) "linux-arm64" else "linux-x86_64"
            }
            val javacppVersion = libs.versions.javacpp.get()
            implementation(libs.ffmpeg)
            implementation("org.bytedeco:ffmpeg:${libs.versions.ffmpeg.get()}:$ffmpegClassifier")
            implementation("org.bytedeco:javacpp:$javacppVersion:$ffmpegClassifier")
        }
        // Нативный аудиомост из сборочной папки — как ресурс desktopMain
        getByName("desktopMain").resources.srcDir(nativeAudioOutputDir)
    }
}

val skipNativeAudio = providers.gradleProperty("skipNativeAudio").map { it.toBoolean() }.getOrElse(false)

/**
 * Сборка нативного аудиомоста для текущей платформы. Компилятор ищется по очереди (Linux: clang++, g++;
 * Windows: cl из окружения MSVC, затем clang++ с целью mingw-w64). Флаг -PskipNativeAudio=true
 * пропускает сборку — тогда Desktop выводит звук через резервный модуль Java Sound.
 */
abstract class BuildNativeAudioBridgeTask : DefaultTask() {
    @get:Input
    abstract val windows: Property<Boolean>

    @get:Input
    abstract val arm64: Property<Boolean>

    @get:Input
    abstract val javaHome: Property<String>

    @get:Input
    abstract val skip: Property<Boolean>

    @get:InputDirectory
    abstract val sourceDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    protected abstract val execOperations: ExecOperations

    @TaskAction
    fun build() {
        val isWindows = windows.get()
        val platformDirectory = when {
            isWindows -> if (arm64.get()) "windows-arm64" else "windows-x86_64"
            else -> if (arm64.get()) "linux-arm64" else "linux-x86_64"
        }
        val source = File(sourceDirectory.get().asFile, if (isWindows) "baka_audio_windows.cpp" else "baka_audio_linux.cpp")
        val library = File(File(outputDirectory.get().asFile, "natives/$platformDirectory"), if (isWindows) "baka_audio.dll" else "libbaka_audio.so")
        library.parentFile?.mkdirs()
        val includes = listOf("-I${javaHome.get()}/include", "-I${javaHome.get()}/include/${if (isWindows) "win32" else "linux"}")
        val candidates: List<List<String>> = if (isWindows) {
            listOf(
                listOf("cl", "/nologo", "/LD", "/O2", "/EHsc", "/utf-8", *includes.toTypedArray(), source.absolutePath,
                    "/link", "/OUT:${library.absolutePath}", "ole32.lib", "user32.lib", "advapi32.lib"),
                listOf("clang++", "--target=x86_64-w64-mingw32", "-std=c++17", "-shared", "-O2", *includes.toTypedArray(),
                    source.absolutePath, "-o", library.absolutePath, "-lole32", "-luser32", "-ladvapi32",
                    "-static-libstdc++", "-static-libgcc")
            )
        } else {
            listOf("clang++", "g++", "c++").map { compiler ->
                listOf(compiler, "-std=c++17", "-shared", "-fPIC", "-O2", *includes.toTypedArray(), source.absolutePath,
                    "-lasound", "-o", library.absolutePath)
            }
        }
        var lastFailure: Exception? = null
        for (command in candidates) {
            try {
                execOperations.exec { commandLine(command) }
                if (library.isFile) return
                lastFailure = GradleException("компилятор ${command.first()} не создал ${library.name}")
            } catch (e: Exception) {
                lastFailure = e
            }
            library.delete()
        }
        throw GradleException(
            "Не удалось собрать нативный аудиомост Baka Backer (${library.name}). Нужен компилятор C++ " +
                "(Linux: clang++ или g++ и заголовки ALSA; Windows: MSVC Build Tools или mingw-w64). " +
                "Для запуска без него собирайте с -PskipNativeAudio=true (звук пойдёт через Java Sound).",
            lastFailure
        )
    }
}

val buildNativeAudioBridge = tasks.register<BuildNativeAudioBridgeTask>("buildNativeAudioBridge") {
    group = "build"
    description = "Собирает нативный аудиомост (ALSA/WASAPI) для текущей платформы"
    windows.set(hostOs.isWindows)
    arm64.set(isArm64)
    javaHome.set(System.getProperty("java.home"))
    skip.set(skipNativeAudio)
    sourceDirectory.set(layout.projectDirectory.dir("src/native/cpp"))
    outputDirectory.set(nativeAudioOutputDir)
    onlyIf("skipNativeAudio") { !skip.get() }
}

tasks.matching {
    it.name == "processDesktopMainResources" || it.name == "copyNonXmlValueResourcesForDesktopMain"
}
    .configureEach { dependsOn(buildNativeAudioBridge) }
