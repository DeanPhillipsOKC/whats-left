// Plain Kotlin that runs on any laptop: every :core module and the simulator.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

kotlin {
    jvmToolchain(21)
    compilerOptions.allWarningsAsErrors = true
}

dependencies {
    testImplementation(libs.findLibrary("kotlin-test").get())
    testImplementation(platform(libs.findLibrary("junit-bom").get()))
    testRuntimeOnly(libs.findLibrary("junit-launcher").get())
}

// The switch between the everyday check and the deep one, which each module reads the same way.
// A module without tests would only get an empty run from it.
if (fileTree("src/test").any()) sourceSets.test { kotlin.srcDir(rootDir.resolve("testing")) }

tasks.test {
    useJUnitPlatform()
    systemProperty("deep", providers.gradleProperty("deep").isPresent)
}
