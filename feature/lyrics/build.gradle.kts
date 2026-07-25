plugins {
    id("inami.android.feature")
}

android {
    namespace = "com.tanos.inami.feature.lyrics"
}

dependencies {
    implementation(project(":core:metadata"))
    implementation(project(":core:network"))

    implementation(project(":core:playback"))

    implementation(libs.lifecycle.service)

    implementation(libs.palette)
    implementation(libs.material.kolor)

    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.test.runner)
    debugImplementation(libs.compose.ui.test.manifest)
}
