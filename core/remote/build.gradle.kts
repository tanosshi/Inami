plugins {
    id("inami.android.library")
    id("inami.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.tanos.inami.remote"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:data"))
    implementation(project(":core:database"))
    implementation(libs.coroutines.android)
    implementation(libs.room.ktx)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.serialization.json)
    implementation(libs.security.crypto)

    testImplementation(libs.junit4)
}
