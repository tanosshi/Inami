plugins {
    id("inami.android.feature")
}

android {
    namespace = "com.tanos.inami.feature.profile"
}

dependencies {
    implementation(project(":core:network"))
    implementation(libs.palette)
    implementation(libs.security.crypto)

    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.test.runner)
    debugImplementation(libs.compose.ui.test.manifest)
}
