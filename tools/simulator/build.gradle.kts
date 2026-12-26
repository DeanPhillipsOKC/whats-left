plugins {
    id("whatsleft.kotlin-jvm")
    application
}

application {
    mainClass = "dev.whatsleft.simulator.MainKt"
}

dependencies {
    implementation(projects.core.content)
    implementation(projects.core.engine)
    implementation(projects.core.worldgen)
}
