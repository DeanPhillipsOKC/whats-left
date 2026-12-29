plugins {
    id("whatsleft.kotlin-jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

dependencies {
    api(projects.core.model)
    api(projects.core.content)
    api(projects.core.engine)
    implementation(projects.core.worldgen)
}
