plugins {
    id("inami.android.feature")
}

android {
    namespace = "com.tanos.inami.feature.shell"
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(libs.compose.material3.adaptive.navsuite)
    // The NavDisplay uses the plain nav3 + WindowSizeClass list-detail path (see InamiNavDisplay TODO).
    implementation(libs.window)
    implementation(libs.paging.compose)

    implementation(project(":feature:player"))
    implementation(project(":core:playback"))
    implementation(project(":core:external-audio"))
    implementation(project(":core:ambience"))
    implementation(project(":core:metadata"))
    implementation(project(":core:diagnostics"))
    // yt-dlp updater contract; the full build's YouTube provider implements it.
    implementation(project(":core:network"))
    // Remote host settings state (controller, settings and paired-device stores).
    implementation(project(":core:remote"))

    implementation(project(":feature:library"))
    implementation(project(":feature:lyrics"))
    implementation(project(":feature:streaming"))
    implementation(project(":feature:profile"))
    implementation(project(":feature:widget"))

    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.test.runner)
    debugImplementation(libs.compose.ui.test.manifest)
}
