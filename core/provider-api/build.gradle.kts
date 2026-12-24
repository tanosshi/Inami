plugins {
    id("inami.android.library")
    id("inami.android.compose")
    id("inami.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.tanos.inami.provider"
}

dependencies {
    api(project(":core:model"))
    api(project(":core:common"))
    api(project(":core:data"))
    api(project(":core:network"))
    api(libs.bundles.nav3)
    implementation(project(":core:designsystem"))

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
}
