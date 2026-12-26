plugins {
    id("whatsleft.android-library")
}

android {
    namespace = "dev.whatsleft.storage"
}

dependencies {
    implementation(projects.core.model)
}
