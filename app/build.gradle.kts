plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.chaquo.python")
}

android {
    namespace = "com.arjunchakri.smmpocket"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.arjunchakri.smmpocket"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.2.1"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

chaquopy { defaultConfig { version = "3.11" } }
