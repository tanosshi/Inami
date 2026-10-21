plugins {
    id("inami.android.library")
    id("inami.android.hilt")
}

android {
    namespace = "com.tanos.inami.ambience"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:playback"))
    implementation(project(":core:external-audio"))

    implementation(libs.bundles.media3)
    implementation(libs.media3.ffmpeg.decoder)
    implementation(libs.coroutines.android)
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.junit4)
}
