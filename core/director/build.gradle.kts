plugins {
    id("whatsleft.kotlin-jvm")
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.content)
    testImplementation(projects.core.engine)
    testImplementation(projects.core.worldgen)
}
