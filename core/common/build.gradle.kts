plugins {
    id("inami.android.library")
}

android {
    namespace = "com.tanos.inami.common"
}

dependencies {
    api(project(":core:model"))

    implementation(libs.coroutines.android)
    implementation(libs.javax.inject)
    // LocaleManagerCompat/ConfigurationCompat for device-language detection.
    implementation(libs.androidx.core.ktx)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.runtime)

    testImplementation(libs.junit4)
    testImplementation(libs.coroutines.test)
}
