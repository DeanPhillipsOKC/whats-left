plugins {
    id("whatsleft.kotlin-jvm")
    application
}

application {
    mainClass = "dev.whatsleft.simulator.MainKt"
}

// So that a file can be named as it is from the folder of the repository.
tasks.run.configure { workingDir = rootDir }

dependencies {
    implementation(projects.core.content)
    implementation(projects.core.engine)
    implementation(projects.core.journal)
    implementation(projects.core.worldgen)
}
