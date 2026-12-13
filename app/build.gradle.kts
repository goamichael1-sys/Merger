plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.mergebot"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mergebot"
        minSdk = 30          // AccessibilityService.takeScreenshot needs Android 11+
        targetSdk = 34
        versionCode = 2
        versionName = "1.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
// No third-party dependencies: no API keys, no network, nothing to pay for.
