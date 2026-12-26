plugins {
    id("whatsleft.kotlin-jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

dependencies {
    api(libs.serialization.json)
}

// The rule 1 test reads the source of every :core module, so all of it is an input.
val coreSources = fileTree(rootDir.resolve("core")) {
    include("**/*.kt", "**/*.java", "**/*.kts")
    exclude("**/build/**")
}
val coreDir = rootDir.resolve("core").path

tasks.test {
    inputs.files(coreSources).withPropertyName("coreSources").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("whatsleft.coreDir", coreDir)
}
