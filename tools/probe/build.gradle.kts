plugins {
    id("whatsleft.android-app")
    alias(libs.plugins.ksp)
}

android {
    namespace = "dev.whatsleft.probe"
    defaultConfig.applicationId = "dev.whatsleft.probe"
    testOptions.unitTests.all {
        it.useJUnitPlatform()
        // The tests can find no server except this computer, so a build can never call a paid AI. See ADR 0029.
        val hosts = layout.projectDirectory.file("src/test/only-this-computer.hosts")
        it.inputs.file(hosts).withPathSensitivity(PathSensitivity.NONE)
        it.systemProperty("jdk.net.hosts.file", hosts.asFile.path)
    }
}

// Dean only ever installs the debug app, and a release one takes long to build because of the Anthropic library.
androidComponents {
    beforeVariants(selector().withBuildType("release")) { it.enable = false }
}

dependencies {
    // The lab checks invented buildings with the game's own generator. Nothing in the game depends on the probe.
    implementation(projects.core.content)
    implementation(projects.core.model)
    implementation(projects.core.worldgen)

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
