plugins {
    id("whatsleft.android-library")
}

android {
    namespace = "dev.whatsleft.nano"
}

dependencies {
    implementation(projects.core.model)
    implementation(libs.genai.prompt)
}
