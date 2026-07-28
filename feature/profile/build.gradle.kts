plugins {
    id("inami.android.feature")
}

android {
    namespace = "com.tanos.inami.feature.profile"
}

dependencies {
    implementation(project(":core:network"))
    implementation(libs.palette)
    implementation(libs.security.crypto)

}
