plugins {
    id("whatsleft.android-app")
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

android {
    namespace = "dev.whatsleft.app"
    defaultConfig.applicationId = "dev.whatsleft.app"
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { test ->
            test.useJUnitPlatform()
            test.maxHeapSize = "2g"
            test.dependsOn(fetchRobolectricAndroid)
            test.systemProperty("robolectric.offline", "true")
            test.systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric-android").get().asFile.path)

            // ScreensTest compares with these pictures, or redraws them with -PdrawScreens.
            val draw = providers.gradleProperty("drawScreens").isPresent
            val screens = rootProject.layout.projectDirectory.dir("docs/screens")
            test.inputs.files(screens.asFileTree.matching { include("*.png") })
                .withPropertyName("screens").withPathSensitivity(PathSensitivity.NAME_ONLY)
            test.systemProperty("screens.dir", screens.asFile.path)
            test.systemProperty("screens.draw", draw)
            if (draw) test.outputs.upToDateWhen { false }
            if (draw) test.outputs.cacheIf { false }
        }
    }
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

    // Only for ScreensTest. Robolectric runs on JUnit 4, which the vintage engine starts.
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    testRuntimeOnly(libs.junit.vintage)
    robolectricAndroid(libs.robolectric.android)
}
