plugins {
    id("inami.android.feature")
}

android {
    namespace = "com.tanos.inami.feature.player"
}

dependencies {
    implementation(project(":core:remote"))
    implementation(project(":core:playback"))
    implementation(project(":core:ambience"))
    implementation(libs.bundles.media3)
    implementation(libs.kyant.backdrop)
    implementation(libs.activity.compose)
    implementation(project(":feature:lyrics"))

    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.test.runner)
    debugImplementation(libs.compose.ui.test.manifest)
}
