plugins {
    id("inami.android.library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.tanos.inami.common"
}

dependencies {
    api(project(":core:model"))

    api(libs.coroutines.android)
    api(libs.serialization.json)
    api(libs.paging.common)
    implementation(libs.okhttp)
    implementation(libs.javax.inject)
    // LocaleManagerCompat/ConfigurationCompat for device-language detection.
    implementation(libs.androidx.core.ktx)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.runtime)

    testImplementation(libs.junit4)
    testImplementation("org.json:json:20240303")
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
}
