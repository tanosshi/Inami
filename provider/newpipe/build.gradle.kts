plugins {
    id("inami.android.library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.tanos.inami.provider.newpipe"
}

dependencies {
    api(project(":core:network"))
    implementation(project(":core:common"))
    api(libs.newpipe.extractor)
    implementation(libs.bundles.network)
    implementation(libs.javax.inject)
}
