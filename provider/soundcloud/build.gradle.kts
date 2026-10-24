plugins {
    id("inami.android.feature")
}

android {
    namespace = "com.tanos.inami.provider.soundcloud"
}

dependencies {
    implementation(project(":feature:shell"))
    implementation(project(":provider:newpipe"))
    implementation(project(":core:metadata"))
    implementation(libs.bundles.network)
}
