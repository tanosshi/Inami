plugins {
    id("inami.android.feature")
}

android {
    namespace = "com.tanos.inami.feature.streaming"
}

dependencies {
    // Service + WorkManager to SAF.
    implementation(project(":core:network"))
    implementation(project(":core:metadata"))
    implementation(libs.work.runtime)
    implementation(libs.documentfile)
}
