plugins {
    id("whatsleft.kotlin-jvm")
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.content)
    testImplementation(projects.core.engine)
}

// The tests keep 80,000 buildings and 80,000 raids, so that each is made only once.
tasks.test {
    maxHeapSize = "2g"
}
