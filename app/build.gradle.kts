plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val signingPath = providers.environmentVariable("ANDROID_KEYSTORE_PATH").orNull
val signingPassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").orNull

android {
    namespace = "com.taxperia.ucparmakss"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.taxperia.ucparmakss"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.1"
    }

    signingConfigs {
        if (!signingPath.isNullOrBlank() && !signingPassword.isNullOrBlank()) {
            create("release") {
                storeFile = file(signingPath)
                storePassword = signingPassword
                keyAlias = "ucparmakss"
                keyPassword = signingPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
