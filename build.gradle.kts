plugins {
    id("whatsleft.android-app") apply false
}

// Only the rules and world code. Needs no Android SDK or phone.
tasks.register("coreTest") {
    group = "verification"
    description = "Runs the tests of every :core module."
    dependsOn(listOf("content", "director", "engine", "journal", "model", "worldgen").map { ":core:$it:test" })
}
