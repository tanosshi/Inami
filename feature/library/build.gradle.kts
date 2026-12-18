plugins {
    id("inami.android.feature")
}

android {
    namespace = "com.tanos.inami.feature.library"
}

dependencies {
    implementation(project(":core:remote"))
    implementation(project(":core:metadata"))
    implementation(project(":feature:recap"))
    implementation(libs.documentfile)
    implementation(libs.work.runtime)
    implementation(libs.paging.compose)

    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.test.runner)
    debugImplementation(libs.compose.ui.test.manifest)
}
