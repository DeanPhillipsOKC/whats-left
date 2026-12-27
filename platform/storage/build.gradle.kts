plugins {
    id("whatsleft.android-library")
}

android {
    namespace = "dev.whatsleft.storage"
    testOptions.unitTests.all { it.useJUnitPlatform() }
}

dependencies {
    implementation(projects.core.model)

    testImplementation(libs.kotlin.test)
    testImplementation(platform(libs.junit.bom))
    testRuntimeOnly(libs.junit.launcher)
}
