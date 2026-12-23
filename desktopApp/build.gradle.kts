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

compose.desktop {
    application {
        javaHome = desktopJdk.get().metadata.installationPath.asFile.absolutePath
        mainClass = "com.myplayer.app.desktop.MainKt"

        // нативные библиотеки (аудиомост, FFmpeg, Skiko) загружаются из безымянного модуля:
        // без этого разрешения JDK 24+ откажет в System::load
        // При запуске с небольшой библиотекой не резервируем крупную начальную кучу.
        // Максимум по-прежнему определяет JVM исходя из доступной памяти.
        jvmArgs += listOf("--enable-native-access=ALL-UNNAMED", "-Xms32m")

        nativeDistributions {
            // Форматы под каждую ОС: .msi/.exe (Windows), .deb/.AppImage (Linux), .dmg (macOS)
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb, TargetFormat.AppImage, TargetFormat.Dmg)
            packageName = "BakaBacker"
            packageVersion = "2.9.0"
            // WiX кладёт строки установщика в базу MSI в системной кодовой странице машины сборки:
            // кириллица в описании ломает сборку .msi/.exe на любой нерусской Windows (LGHT0311).
            // Описание и копирайт для Windows — только ASCII; пакет собирается под ту систему, где идёт сборка.
            val onWindows = System.getProperty("os.name").startsWith("Windows")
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
                "jdk.unsupported", "java.management", "java.instrument"
            )

            linux {
                packageName = "bakabacker"
                menuGroup = "AudioVideo;Audio;Player"
                appCategory = "Audio"
                debMaintainer = "Me_Kot, Fergerdeter"
            }
            windows {
                menuGroup = "Baka Backer"
                upgradeUuid = "6f1c2a5e-3d74-4b8e-9a61-5c2d7e8f1b03"
                msiPackageVersion = "2.9.0"
                exePackageVersion = "2.9.0"
            }
        }
    }
}
