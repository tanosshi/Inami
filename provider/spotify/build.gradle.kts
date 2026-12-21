plugins {
    id("inami.android.feature")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.tanos.inami.provider.spotify"
}

dependencies {
    implementation(project(":core:network"))
    implementation(libs.bundles.network)
    implementation(libs.security.crypto)

    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
}
