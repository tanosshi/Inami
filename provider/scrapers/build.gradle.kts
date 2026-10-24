plugins {
    id("inami.android.library")
    id("inami.android.hilt")
}

android {
    namespace = "com.tanos.inami.provider.scrapers"
}

dependencies {
    implementation(project(":core:provider-api"))
    implementation(project(":core:metadata"))
    implementation(project(":core:network"))
    implementation(project(":core:common"))
    implementation(libs.bundles.network)
    implementation(libs.coroutines.android)

    testImplementation(libs.junit4)
    testImplementation(libs.coroutines.test)
    testImplementation("org.json:json:20240303")
}
