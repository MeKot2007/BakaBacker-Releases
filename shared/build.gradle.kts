// Общий модуль Android + Desktop.
//
//   commonMain    — чистый Kotlin: движки игр, модели, DSP-математика, темы, общий UI, expect-объявления
//   jvmSharedMain — JVM-код, одинаковый для Android и Desktop (java.*, org.json, сокеты, сетевые клиенты)
//   androidMain   — actual-реализации поверх Android API
//   desktopMain   — actual-реализации Desktop (JVM)
//
// Android-приложение (:app) и десктоп (:desktopApp) подключают этот модуль и работают на одном коде.
import org.gradle.api.tasks.StopExecutionException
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
        @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
        getByName("desktopTest").dependencies {
            // нативная Skiko для опционального дыма настоящего окна (DesktopUiSmokeTest): без неё
            // ComposeWindow в тестах не открывается
            implementation(compose.desktop.currentOs)
            // офскрин-проверки общего интерфейса (DesktopUiTest): сцена без окна, клики, снимки
            implementation(compose.uiTest)
            // стенд повторяет путь Esc настоящего окна: диспетчер «назад» сцены и его навигационный вход
            implementation(libs.compose.ui.backhandler)
            implementation(libs.androidx.navigationevent)
        }
        androidMain.dependencies {
            // Те же версии Jetpack Compose, что и в :app (BOM), — без неявных обновлений
            api(project.dependencies.platform(libs.androidx.compose.bom))
            // Зависимости перенесённого общего кода и WebView-клиентов — те же версии, что в :app
            implementation("io.coil-kt:coil-compose:2.7.0")
            implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
            implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
            implementation("androidx.datastore:datastore-preferences:1.1.1")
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
            // Защита токенов стримингов через DPAPI (Windows); на Linux класс не загружается
            implementation(libs.jna.platform)
        }
        // Проверки Desktop не выходят в связку ключей и DPAPI владельца машины: хранилище ключей сервисов
// работает только с ключевым файлом (см. desktopKeyProtectors)
tasks.withType<Test>().configureEach {
    systemProperty("baka.desktopTest", "true")
    // без предела тестовая машина берёт четверть ОЗУ машины (на 32 ГБ это 8 ГБ); сцене и движку хватает 2 ГБ
    maxHeapSize = "2g"
}

// Нативный аудиомост из сборочной папки — как ресурс desktopMain
        getByName("desktopMain").resources.srcDir(nativeAudioOutputDir)
    }
}

val skipNativeAudio = providers.gradleProperty("skipNativeAudio").map { it.toBoolean() }.getOrElse(false)
val requireNativeAudio = providers.gradleProperty("requireNativeAudio").map { it.toBoolean() }.getOrElse(false)

/**
 * Нативный аудиомост собирается только там, где Desktop-приложение действительно запускают или
 * упаковывают (run, runDistributable, createDistributable, package*). Синхронизация IDE, сборка
 * Android и тесты его не трогают: иначе машина без компилятора C++ (например, Android Studio на
 * Windows) не может даже открыть проект. Флаг -PnativeAudio=true собирает мост принудительно,
 * -PskipNativeAudio=true — не собирает никогда.
 */
fun String.isDesktopLaunchTask(): Boolean {
    val name = substringAfterLast(':')
    return name == "run" || name.startsWith("runDistributable") || name.startsWith("unpackDistributable") ||
        name.startsWith("package") || name.startsWith("createDistributable") || name == "buildNativeAudioBridge"
}

/** Упаковка дистрибутива: без нативного моста сборка считается неудавшейся. */
fun String.isDesktopPackagingTask(): Boolean {
    val name = substringAfterLast(':')
    return name.startsWith("package") || name.startsWith("createDistributable")
}

val nativeAudioRequested = gradle.startParameter.taskNames.any { it.isDesktopLaunchTask() } ||
    providers.gradleProperty("nativeAudio").map { it.toBoolean() }.getOrElse(false)
val nativeAudioPackaging = gradle.startParameter.taskNames.any { it.isDesktopPackagingTask() }

/**
 * Сборка нативного аудиомоста для текущей платформы. Компилятор ищется по очереди (Linux: clang++, g++;
 * Windows: cl из окружения MSVC, затем clang++ с целью mingw-w64). Без компилятора или при ошибке
 * компиляции задача предупреждает и пропускается — Desktop выводит звук через резервный модуль
 * Java Sound; неудавшейся сборка становится только при [required] (упаковка дистрибутива).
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

    /** true — нативный мост обязателен: ошибка компиляции ломает сборку, а не предупреждает. */
    @get:Input
    abstract val required: Property<Boolean>

    @get:InputDirectory
    abstract val sourceDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    /** Промежуточные файлы компилятора; ресурсом приложения они стать не должны. */
    @get:Internal
    abstract val intermediatesDirectory: DirectoryProperty

    @get:Inject
    protected abstract val execOperations: ExecOperations

    init {
        // после мягкой неудачи (нет компилятора) выход пуст: задача не должна считаться выполненной,
        // иначе библиотека не соберётся и тогда, когда компилятор появится
        outputs.upToDateWhen { libraryFile().isFile }
    }

    private fun libraryFile(): File {
        val isWindows = windows.get()
        val platformDirectory = when {
            isWindows -> if (arm64.get()) "windows-arm64" else "windows-x86_64"
            else -> if (arm64.get()) "linux-arm64" else "linux-x86_64"
        }
        val directory = File(outputDirectory.get().asFile, "natives/$platformDirectory")
        return File(directory, if (isWindows) "baka_audio.dll" else "libbaka_audio.so")
    }

    @TaskAction
    fun build() {
        val isWindows = windows.get()
        val source = File(sourceDirectory.get().asFile, if (isWindows) "baka_audio_windows.cpp" else "baka_audio_linux.cpp")
        val library = libraryFile()
        library.parentFile?.mkdirs()
        val includes = listOf("-I${javaHome.get()}/include", "-I${javaHome.get()}/include/${if (isWindows) "win32" else "linux"}")
        // промежуточные файлы компилятора — вне каталога ресурсов, иначе они уедут в приложение
        val intermediates = File(intermediatesDirectory.get().asFile, library.parentFile?.name ?: "")
        intermediates.mkdirs()
        val candidates: List<List<String>> = if (isWindows) {
            listOf(
                // /MT: среда выполнения C++ вшита в библиотеку, распространяемый пакет Visual C++ не нужен
                listOf("cl", "/nologo", "/LD", "/O2", "/EHsc", "/utf-8", "/MT", *includes.toTypedArray(),
                    "/Fo${File(intermediates, "baka_audio.obj").absolutePath}", source.absolutePath,
                    "/link", "/OUT:${library.absolutePath}", "/IMPLIB:${File(intermediates, "baka_audio.lib").absolutePath}",
                    "ole32.lib", "user32.lib", "advapi32.lib"),
                listOf("clang++", "--target=x86_64-w64-mingw32", "-std=c++17", "-shared", "-O2", *includes.toTypedArray(),
                    source.absolutePath, "-o", library.absolutePath, "-lole32", "-luser32", "-ladvapi32",
                    "-static", "-static-libstdc++", "-static-libgcc")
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
        val reason = GradleException(
            "Не удалось собрать нативный аудиомост Baka Backer (${library.name}). Нужен компилятор C++ " +
                "(Linux: clang++ или g++ и заголовки ALSA; Windows: MSVC Build Tools или mingw-w64). " +
                "Для запуска без него собирайте с -PskipNativeAudio=true (звук пойдёт через Java Sound).",
            lastFailure
        )
        if (required.get()) throw reason
        logger.warn(
            "Нативный аудиомост не собран: Desktop будет выводить звук через Java Sound. " +
                "Причина: ${lastFailure?.message ?: reason.message}. Чтобы это не оставалось незамеченным, " +
                "собирайте с -PrequireNativeAudio=true."
        )
        throw StopExecutionException()
    }
}

// Встроенная JBR Android Studio может не содержать include/jni.h.
// Берём заголовки из того же JDK 21, которым собираем код плеера.
val nativeJdk = extensions.getByType<JavaToolchainService>().compilerFor {
    languageVersion.set(JavaLanguageVersion.of(21))
}
val buildNativeAudioBridge = tasks.register<BuildNativeAudioBridgeTask>("buildNativeAudioBridge") {
    group = "build"
    description = "Собирает нативный аудиомост (ALSA/WASAPI) для текущей платформы"
    windows.set(hostOs.isWindows)
    arm64.set(isArm64)
    javaHome.set(nativeJdk.map { it.metadata.installationPath.asFile.absolutePath })
    skip.set(skipNativeAudio || !nativeAudioRequested)
    required.set(requireNativeAudio || nativeAudioPackaging)
    sourceDirectory.set(layout.projectDirectory.dir("src/native/cpp"))
    outputDirectory.set(nativeAudioOutputDir)
    intermediatesDirectory.set(layout.buildDirectory.dir("native-audio-intermediates"))
    onlyIf("skipNativeAudio") { !skip.get() }
}

tasks.matching {
    it.name == "processDesktopMainResources" || it.name == "copyNonXmlValueResourcesForDesktopMain"
}
    .configureEach { dependsOn(buildNativeAudioBridge) }
