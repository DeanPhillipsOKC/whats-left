plugins {
    id("whatsleft.kotlin-jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

dependencies {
    api(projects.core.model)
    api(projects.core.content)
    testImplementation(projects.core.worldgen)
}

tasks.test {
    // A few of these play for a long time, so other tests run next to them.
    maxParallelForks = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 3)
}
