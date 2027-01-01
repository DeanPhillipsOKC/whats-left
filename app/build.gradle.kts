import com.android.build.api.artifact.SingleArtifact

plugins {
    id("whatsleft.android-app")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Gradle fetches and caches the Android that the screen pictures are drawn with, so the tests need no network.
val robolectricAndroid = configurations.dependencyScope("robolectricAndroid")
val robolectricAndroidJars = configurations.resolvable("robolectricAndroidJars") {
    extendsFrom(robolectricAndroid.get())
    isTransitive = false
}
val fetchRobolectricAndroid = tasks.register<Sync>("fetchRobolectricAndroid") {
    from(robolectricAndroidJars)
    into(layout.buildDirectory.dir("robolectric-android"))
}

/** Tells the tests where the manifests are that go into the app, with what every library adds to them. */
class MergedManifests(
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) val files: FileCollection,
) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-Dmanifests=${files.asPath}")
}
val mergedManifests = objects.fileCollection()
// The commit that this is built from, which is in every journal. Only the same build is sure to play it the same way.
// -PwithCommit puts it in when an app is built to play. The tests are built without, or each commit would run all of them again.
if (providers.gradleProperty("withCommit").isPresent) {
    val commit = providers.exec { commandLine("git", "describe", "--always", "--dirty", "--abbrev=9", "--exclude=*") }.standardOutput.asText.map { it.trim() }
    androidComponents.onVariants { variant -> variant.outputs.forEach { out -> out.versionName = commit.map { "0.1-$it" } } }
}
androidComponents.onVariants { mergedManifests.from(it.artifacts.get(SingleArtifact.MERGED_MANIFEST)) }

android {
    namespace = "dev.whatsleft.app"
    defaultConfig.applicationId = "dev.whatsleft.app"
    sourceSets.named("test") { kotlin.directories.add(rootDir.resolve("testing").path) }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { test ->
            test.useJUnitPlatform()
            test.systemProperty("deep", providers.gradleProperty("deep").isPresent)
            test.maxHeapSize = "2g"
            // Drawing the screens takes the longest, so other tests run next to it.
            test.maxParallelForks = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 3)
            test.dependsOn(fetchRobolectricAndroid)
            test.jvmArgumentProviders.add(MergedManifests(mergedManifests))
            test.systemProperty("robolectric.offline", "true")
            test.systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric-android").get().asFile.path)

            // ScreensTest compares with these pictures, or redraws them with -PdrawScreens.
            val draw = providers.gradleProperty("drawScreens").isPresent
            val screens = rootProject.layout.projectDirectory.dir("docs/screens")
            test.inputs.files(screens.asFileTree.matching { include("*.png") })
                .withPropertyName("screens").withPathSensitivity(PathSensitivity.NAME_ONLY)
            test.systemProperty("screens.dir", screens.asFile.path)
            test.systemProperty("screens.draw", draw)
            // -PlookAt=folder saves pictures from the middle of motions there, to look at.
            providers.gradleProperty("lookAt").orNull?.let { test.systemProperty("screens.look", it) }
            if (draw) test.outputs.upToDateWhen { false }
            if (draw) test.outputs.cacheIf { false }
        }
    }
}

dependencies {
    implementation(projects.core.content)
    implementation(projects.core.director)
    implementation(projects.core.engine)
    implementation(projects.core.journal)
    implementation(projects.core.worldgen)
    implementation(projects.platform.storage)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)

    testImplementation(libs.kotlin.test)
    testImplementation(platform(libs.junit.bom))
    testRuntimeOnly(libs.junit.launcher)

    // Only for ScreensTest. Robolectric runs on JUnit 4, which the vintage engine starts.
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    testRuntimeOnly(libs.junit.vintage)
    robolectricAndroid(libs.robolectric.android)
}
