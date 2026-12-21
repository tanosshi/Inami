plugins {
    id("inami.android.library")
    id("inami.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.tanos.inami.data"
}

dependencies {
    api(project(":core:model"))
    api(project(":core:common"))
    // (defined in :core:metadata) in their signatures, so it must be on the API surface.
    api(project(":core:metadata"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(project(":core:external-audio"))

    api(libs.paging.common)
    implementation(libs.coroutines.android)
    implementation(libs.work.runtime)
    implementation(libs.hilt.work)
    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.room.ktx)

    implementation(libs.datastore.preferences)
    implementation(libs.security.crypto)
    implementation(libs.documentfile)
    implementation(libs.jaudiotagger)
    implementation(libs.media3.ffmpeg.decoder)
    implementation(libs.media3.exoplayer)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.bundles.network)

    testImplementation(libs.junit4)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.work.testing)
}
