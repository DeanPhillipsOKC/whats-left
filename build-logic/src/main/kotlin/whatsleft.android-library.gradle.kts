plugins {
    id("com.android.library")
}

kotlin {
    jvmToolchain(21)
}

android {
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig.minSdk = 36
}
