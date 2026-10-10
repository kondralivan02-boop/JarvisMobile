plugins { id("com.android.application") }
android {
    namespace = "io.devicediag"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.devicediag"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }
    buildFeatures { buildConfig = true }
}
