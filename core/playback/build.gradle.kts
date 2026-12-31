plugins {
    id("inami.android.library")
    id("inami.android.hilt")
}

android {
    namespace = "com.tanos.inami.playback"
}

dependencies {
    api(project(":core:model"))
    api(project(":core:data"))
    implementation(project(":core:common"))
    implementation(project(":core:external-audio"))
    implementation(project(":core:network"))

    implementation(libs.bundles.media3)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ffmpeg.decoder)
    implementation(libs.okhttp)
    implementation(libs.lifecycle.service)
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.guava)

    testImplementation(libs.junit4)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.media3.test.utils)
    testImplementation(libs.robolectric)
}
