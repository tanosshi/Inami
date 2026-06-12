plugins {
    id("inami.android.feature")
}

android {
    namespace = "com.tanos.inami.feature.player"
}

dependencies {
    implementation(project(":core:playback"))
    implementation(libs.bundles.media3)
    implementation(project(":feature:lyrics"))
}
