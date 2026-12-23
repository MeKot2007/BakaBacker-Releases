plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.myplayer.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.myplayer.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 29
        versionName = "2.9"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    // Общий код Android и Desktop: движки, модели, DSP, темы, UI
    implementation(project(":shared"))

    // Аудиодвижок Media3 (ExoPlayer + HLS для стриминга + фоновый сервис и уведомления)
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")

    // Расширенный набор иконок (плей, пауза, текст песни, темы и т.д.)
    implementation("androidx.compose.material:material-icons-extended")

    // Быстрая загрузка обложек альбомов
    implementation("io.coil-kt:coil-compose:2.7.0")

    // ViewModel для удобного управления состоянием плеера
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    // Сохранение выбранной темы и настроек плеера
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // enforcedPlatform: версии Compose на Android остаются ровно такими, как в BOM,
    // даже если общий KMP-модуль (:shared) запросит другие
    implementation(enforcedPlatform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

tasks.withType<Test>().configureEach {
    // без предела тестовая машина берёт четверть ОЗУ машины; проверкам движков хватает 2 ГБ
    maxHeapSize = "2g"
}