plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.mishkat.salahwidget"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mishkat.salahwidget"
        minSdk = 26
        targetSdk = 34
        versionCode = 112
        versionName = "13.14"
    }

    // One fixed key, so each new build installs over the last one.
    signingConfigs {
        create("shared") {
            storeFile = file("../keystore/salah.keystore")
            storePassword = System.getenv("SIGNING_PASSWORD")?.takeIf { it.isNotEmpty() } ?: "salahwidget"
            keyAlias = "salah"
            keyPassword = System.getenv("SIGNING_PASSWORD")?.takeIf { it.isNotEmpty() } ?: "salahwidget"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("shared")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("shared")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}
