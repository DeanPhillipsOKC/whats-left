// For an app that can be installed. The game is the only one.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    jvmToolchain(21)
}

android {
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        minSdk = 36
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }
    buildFeatures.compose = true
}
