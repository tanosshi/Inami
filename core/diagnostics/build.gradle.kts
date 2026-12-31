plugins {
    id("inami.android.library")
    id("inami.android.compose")
}

android {
    namespace = "com.tanos.inami.diagnostics"
    buildFeatures {
        buildConfig = true
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.lifecycle.viewmodel.compose)

    testImplementation(libs.junit4)
    testImplementation("org.json:json:20240303")
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
