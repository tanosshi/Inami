plugins {
    id("inami.android.feature")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.tanos.inami.provider.soulseek"
}

dependencies {
    implementation(project(":feature:shell"))
    implementation(project(":core:network"))
    implementation(project(":core:metadata"))
    implementation(libs.security.crypto)
    implementation(libs.documentfile)
    implementation(libs.serialization.json)

    testImplementation(libs.robolectric)
    testImplementation("org.json:json:20240303")
}
