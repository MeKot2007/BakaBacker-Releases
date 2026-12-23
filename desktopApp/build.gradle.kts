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

compose.desktop {
    application {
        mainClass = "com.myplayer.app.desktop.MainKt"

        nativeDistributions {
            // Форматы под каждую ОС: .msi/.exe (Windows), .deb/.AppImage (Linux), .dmg (macOS)
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb, TargetFormat.AppImage, TargetFormat.Dmg)
            packageName = "BakaBacker"
            packageVersion = "2.9.0"
            description = "Baka Backer — быстрый локальный музыкальный плеер с 64-bit DSP и Baka Arcade"
            vendor = "Me_Kot, Fergerdeter"
            copyright = "© Me_Kot, Fergerdeter. Тема @BakaBacker0401"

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
