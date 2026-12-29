import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipFile
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Десктопное приложение Baka Backer для Windows и Linux.
// Весь общий код (движки, модели, DSP, темы, UI) берётся из :shared.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.ui)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.swing)

    testImplementation(kotlin("test"))
}

// Приёмочная команда порта: `:desktopApp:check` прогоняет и все проверки общего кода.
// Задачи перечислены явно, а не через :shared:check: тот поднял бы ещё и Android-host-тесты общего
// модуля, а две компиляции Kotlin рядом не помещаются в отведённую компилятору память.
tasks.named("check") {
    dependsOn(":shared:desktopTest", ":androidCompat:test")
}

// JBR, на котором работает Gradle, может не содержать jpackage и заголовки JNI.
// Собираем образ на том же полном JDK 21, которым компилируется приложение.
val desktopJdk = javaToolchains.compilerFor {
    languageVersion.set(JavaLanguageVersion.of(21))
}

// Нативное окно авторизации стримингов для Windows x64 на базе системного Edge WebView2 Runtime.
if (System.getProperty("os.name").startsWith("Windows") &&
    System.getProperty("os.arch") in setOf("amd64", "x86_64")) {
    val sdk = "1.0.4314.35"
    val hash = "90778deb1b77e36292828b4b5833c9255c27533f40e0ddd55891ae718944edc4"
    val archive = rootProject.layout.buildDirectory.file("webview2/microsoft.web.webview2.$sdk.nupkg")
    val output = layout.buildDirectory.dir("web-resources/windows/streaming")
    val sources = layout.projectDirectory.dir("src/windows")
    val icon = layout.projectDirectory.file("src/main/packaging/BakaBacker.ico")
    val sdkFiles = mapOf(
        "lib/net462/Microsoft.Web.WebView2.Core.dll" to "Microsoft.Web.WebView2.Core.dll",
        "lib/net462/Microsoft.Web.WebView2.WinForms.dll" to "Microsoft.Web.WebView2.WinForms.dll",
        "runtimes/win-x64/native/WebView2Loader.dll" to "WebView2Loader.dll",
        "LICENSE.txt" to "LICENSE-WebView2.txt",
        "NOTICE.txt" to "NOTICE-WebView2.txt"
    )
    val installSdk = tasks.register("prepareWebView2Sdk") {
        inputs.property("version", sdk)
        inputs.property("digest", hash)
        outputs.files(sdkFiles.values.map { name -> output.map { it.file(name) } })
        doLast {
            val file = archive.get().asFile
            file.parentFile.mkdirs()
            fun valid() = file.isFile && MessageDigest.getInstance("SHA-256")
                .digest(file.readBytes()).joinToString("") { "%02x".format(it) } == hash
            if (!valid()) {
                val url = "https://api.nuget.org/v3-flatcontainer/microsoft.web.webview2/$sdk/${file.name}"
                URI(url).toURL().openConnection().apply {
                    connectTimeout = 15000
                    readTimeout = 90000
                }.getInputStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                check(valid()) { "Unexpected WebView2 package digest" }
            }
            val folder = output.get().asFile.apply { mkdirs() }
            ZipFile(file).use { zip ->
                sdkFiles.forEach { (entry, name) ->
                    zip.getInputStream(zip.getEntry(entry)).use { input ->
                        folder.resolve(name).outputStream().use { input.copyTo(it) }
                    }
                }
            }
        }
    }
    val host = tasks.register<Exec>("buildWebView2AuthHost") {
        dependsOn(installSdk)
        val folder = output.get().asFile
        val exe = folder.resolve("BakaBacker.Auth.exe")
        val src = sources.file("AuthWindow.cs").asFile
        val manifest = sources.file("AuthWindow.manifest").asFile
        val core = folder.resolve("Microsoft.Web.WebView2.Core.dll")
        val forms = folder.resolve("Microsoft.Web.WebView2.WinForms.dll")
        inputs.files(src, manifest, icon, core, forms)
        outputs.file(exe)
        executable = File(System.getenv("SystemRoot"), "Microsoft.NET/Framework64/v4.0.30319/csc.exe").path
        args("/nologo", "/target:winexe", "/platform:x64", "/optimize+", "/codepage:65001",
            "/out:$exe", "/win32icon:${icon.asFile}", "/win32manifest:$manifest",
            "/reference:$core", "/reference:$forms", src)
    }
    tasks.matching { it.name.endsWith("prepareAppResources", ignoreCase = true) }.configureEach {
        dependsOn(host)
    }
}

compose.desktop {
    application {
        javaHome = desktopJdk.get().metadata.installationPath.asFile.absolutePath
        mainClass = "com.myplayer.app.desktop.MainKt"

        // нативные библиотеки (аудиомост, FFmpeg, Skiko) загружаются из безымянного модуля:
        // без этого разрешения JDK 24+ откажет в System::load
        // При запуске с небольшой библиотекой не резервируем крупную начальную кучу.
        // Максимум по-прежнему определяет JVM исходя из доступной памяти.
        jvmArgs += listOf("--enable-native-access=ALL-UNNAMED", "-Xms32m")
        // Ограничиваем кэш текстур Direct3D, не отключая аппаратное ускорение.
        if (System.getProperty("os.name").startsWith("Windows")) {
            jvmArgs += "-Dskiko.gpu.resourceCacheLimit=48M"
        }

        // Опционально можно вшить публичный Spotify Client ID на этапе сборки.
        providers.gradleProperty("baka.oauth.spotify.clientId").orNull?.trim()?.takeIf { it.isNotEmpty() }?.let { value ->
            require(value.matches(Regex("[a-zA-Z0-9._-]+")))
            jvmArgs += "-Dbaka.oauth.spotify.clientId=$value"
        }

        nativeDistributions {
            // Форматы под каждую ОС: .msi/.exe (Windows), .deb/.AppImage (Linux), .dmg (macOS)
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb, TargetFormat.AppImage, TargetFormat.Dmg)
            packageName = "BakaBacker"
            packageVersion = "3.1.0"
            // WiX кладёт строки установщика в базу MSI в системной кодовой странице машины сборки:
            // кириллица в описании ломает сборку .msi/.exe на любой нерусской Windows (LGHT0311).
            // Описание и копирайт для Windows — только ASCII; пакет собирается под ту систему, где идёт сборка.
            val onWindows = System.getProperty("os.name").startsWith("Windows")
            if (onWindows) appResourcesRootDir.set(project.layout.buildDirectory.dir("web-resources"))
            description = if (onWindows) {
                "Baka Backer - fast local music player with 64-bit DSP and Baka Arcade"
            } else {
                "Baka Backer — быстрый локальный музыкальный плеер с 64-bit DSP и Baka Arcade"
            }
            vendor = "Me_Kot, Fergerdeter"
            copyright = if (onWindows) "(c) Me_Kot, Fergerdeter. Theme @BakaBacker0401" else "© Me_Kot, Fergerdeter. Тема @BakaBacker0401"

            // Модули JDK для образа. По умолчанию плагин кладёт только java.desktop и его зависимости:
            // сетевому коду нужен java.net.http (загрузка обложек, источники стримингов, резолвер
            // страницы), нативные мосты обращаются к jdk.unsupported (sun.misc.Unsafe), java.management
            // и java.instrument упомянуты в их необязательных классах.
            modules(
                "java.desktop", "java.logging", "jdk.crypto.ec", "java.net.http",
                "jdk.unsupported", "java.management", "java.instrument", "jdk.httpserver"
            )

            linux {
                iconFile.set(rootProject.file("app/src/main/ic_launcher-playstore.png"))
                packageName = "bakabacker"
                menuGroup = "AudioVideo;Audio;Player"
                appCategory = "Audio"
                debMaintainer = "Me_Kot, Fergerdeter"
            }
            windows {
                iconFile.set(project.file("src/main/packaging/BakaBacker.ico"))
                menuGroup = "Baka Backer"
                upgradeUuid = "6f1c2a5e-3d74-4b8e-9a61-5c2d7e8f1b03"
                msiPackageVersion = "3.1.0"
                exePackageVersion = "3.1.0"
            }
        }
    }
}
