plugins {
    id("com.android.application")
}

fun envOrProperty(name: String): String =
    (project.findProperty(name)?.toString() ?: System.getenv(name) ?: "").trim()

android {
    namespace = "io.jarvis.mobile"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.jarvis.mobile"
        minSdk = 26
        targetSdk = 37
        versionCode = 7
        versionName = "0.7.0-dev"

        buildConfigField(
            "String",
            "OWNER_DEVICE_SHA256",
            "\"${envOrProperty("JARVIS_OWNER_DEVICE_SHA256")}\""
        )
        buildConfigField(
            "String",
            "OWNER_ACCOUNT_SHA256",
            "\"${envOrProperty("JARVIS_OWNER_ACCOUNT_SHA256")}\""
        )
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
}
