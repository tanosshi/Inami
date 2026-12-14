plugins {
    id("inami.android.library")
    id("inami.android.compose")
}

android {
    namespace = "com.tanos.inami.diagnostics"
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.lifecycle.viewmodel.compose)

    testImplementation(libs.junit4)
    testImplementation("org.json:json:20240303")
}
