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

tasks.test {
    useJUnitPlatform()
}
