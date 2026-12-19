pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Baka Backer"
// :app        — Android-приложение (com.myplayer.app)
// :shared     — общий код Android и Desktop: движки, модели, DSP, темы, UI, платформенные абстракции
// :desktopApp — приложение Windows / Linux (Compose Desktop)
include(":app")
include(":shared")
// :androidCompat — Desktop-реализация подмножества Android API (Context, Uri, Toast, lifecycle, coil) для общего кода
include(":androidCompat")
include(":desktopApp")
