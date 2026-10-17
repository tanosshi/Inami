plugins {
    id("inami.android.feature")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.tanos.inami.feature.widget"
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation(project(":core:playback"))
    implementation(project(":core:metadata"))

    implementation(libs.glance.appwidget)
    implementation(libs.graphics.shapes)
    implementation(libs.material.kolor)
    implementation(libs.palette)
    implementation(libs.bundles.media3)
    implementation(libs.datastore.preferences)
    implementation(libs.activity.compose)
    implementation(libs.serialization.json)

    testImplementation(libs.robolectric)
}
