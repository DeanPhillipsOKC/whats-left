plugins {
    id("whatsleft.kotlin-jvm")
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.content)
}
