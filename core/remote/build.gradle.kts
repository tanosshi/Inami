plugins {
    id("inami.android.library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.tanos.inami.remote"
}

dependencies {
    api(project(":core:model"))
    implementation(libs.serialization.json)

    testImplementation(libs.junit4)
}
