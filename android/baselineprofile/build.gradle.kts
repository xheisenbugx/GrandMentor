// Generates the app's Baseline Profile and measures cold start (macrobenchmark). Needs a connected
// device or emulator (API 28+). Its only variants are the plugin's benchmarkRelease and
// nonMinifiedRelease, so CI's assembleDebug / lintDebug / testDebugUnitTest skip it. See README.md.
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "io.github.xheisenbugx.grandmentor.baselineprofile"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // Profile generation without root needs Android 9+.
        minSdk = 28
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":app"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Run on whatever device adb sees (no Gradle-managed devices: no system-image downloads).
baselineProfile {
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.test.junit)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
