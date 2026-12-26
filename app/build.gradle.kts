plugins {
    id("whatsleft.android-app")
}

android {
    namespace = "dev.whatsleft.app"
    defaultConfig.applicationId = "dev.whatsleft.app"
    testOptions.unitTests.all { it.useJUnitPlatform() }
}

dependencies {
    implementation(projects.core.content)
    implementation(projects.core.director)
    implementation(projects.core.engine)
    implementation(projects.core.worldgen)
    implementation(projects.platform.nano)
    implementation(projects.platform.storage)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)

    testImplementation(libs.kotlin.test)
    testImplementation(platform(libs.junit.bom))
    testRuntimeOnly(libs.junit.launcher)
}
