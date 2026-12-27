plugins {
    id("whatsleft.android-app")
    alias(libs.plugins.ksp)
}

android {
    namespace = "dev.whatsleft.probe"
    defaultConfig.applicationId = "dev.whatsleft.probe"
    testOptions.unitTests.all { it.useJUnitPlatform() }
}

// Dean only ever installs the debug app, and a release one takes long to build because of the Anthropic library.
androidComponents {
    beforeVariants(selector().withBuildType("release")) { it.enable = false }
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
