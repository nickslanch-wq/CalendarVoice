plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "ru.piletsky.calendarvoice"
    compileSdk = 35
    defaultConfig {
        applicationId = "ru.piletsky.calendarvoice"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "2.5"
    }
    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("KS_FILE") ?: "release.jks")
            storePassword = System.getenv("KS_PASS")
            keyAlias = "calendarvoice"
            keyPassword = System.getenv("KS_PASS")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
