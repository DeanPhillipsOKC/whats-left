plugins {
    id("whatsleft.kotlin-jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

dependencies {
    api(projects.core.model)
}
