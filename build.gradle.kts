plugins {
    id("whatsleft.android-app") apply false
}

// Only the rules and world code. Needs no Android SDK or phone.
tasks.register("coreTest") {
    group = "verification"
    description = "Runs the tests of every :core module."
    dependsOn(listOf("content", "director", "engine", "journal", "model", "worldgen").map { ":core:$it:test" })
}

// Once before merging. The deep check is ./gradlew build -Pdeep, with all of the big numbers, lint and the release build.
tasks.register("everyday") {
    group = "verification"
    description = "Runs every rule test and draws every screen, with few random games, and builds the app."
    dependsOn("coreTest", ":platform:storage:testDebugUnitTest", ":tools:simulator:test", ":app:testDebugUnitTest", ":app:assembleDebug")
}
