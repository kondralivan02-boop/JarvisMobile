plugins {
    id("com.android.application")
}

android {
    enableKotlin = false
    namespace = "io.jarvis.mobile.bootstrap"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.jarvis.mobile.bootstrap"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0-bootstrap"
    }
}
