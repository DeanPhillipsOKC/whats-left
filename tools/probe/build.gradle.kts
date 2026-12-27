plugins {
    id("whatsleft.android-app")
    alias(libs.plugins.ksp)
}

android {
    namespace = "dev.whatsleft.probe"
    defaultConfig.applicationId = "dev.whatsleft.probe"
    testOptions.unitTests.all { it.useJUnitPlatform() }
}

dependencies {
    implementation(libs.genai.prompt)
    ksp(libs.genai.schema.compiler)
    implementation(libs.anthropic)
    implementation(libs.serialization.json)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)

    testImplementation(libs.kotlin.test)
    testImplementation(platform(libs.junit.bom))
    testRuntimeOnly(libs.junit.launcher)
}
