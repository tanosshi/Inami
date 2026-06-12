plugins {
    id("inami.android.feature")
}

android {
    namespace = "com.tanos.inami.feature.library"
}

dependencies {
    implementation(project(":core:metadata"))
    implementation(libs.documentfile)
    implementation(libs.work.runtime)
}
