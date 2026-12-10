plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.systemmonitor"
    compileSdk = 35

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    signingConfigs {
        create("stable") {
            storeFile = file("systemmonitor-release.jks")
            storePassword = "monitor-demo-key"
            keyAlias = "systemmonitor"
            keyPassword = "monitor-demo-key"
        }
    }

    defaultConfig {
        applicationId = "com.example.systemmonitor"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.3"
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("stable")
            isMinifyEnabled = false
        }
    }
}
