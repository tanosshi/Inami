plugins {
    id("inami.android.feature")
}

android {
    namespace = "com.tanos.inami.feature.recap"
}

dependencies {
    implementation(project(":core:metadata"))
    implementation(libs.activity.compose)
    implementation(libs.material.kolor)

    testImplementation(libs.junit4)
}
