plugins {
    id("inami.android.library")
    id("inami.android.compose")
    id("inami.android.hilt")
}

android {
    namespace = "com.tanos.inami.designsystem"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))

    api(libs.compose.material3)
    api(libs.compose.material3.window)
    api(libs.compose.material3.adaptive.navsuite)
    api(libs.material3.adaptive)
    api(libs.material3.adaptive.layout)
    api(libs.compose.material.icons.extended)

    implementation(libs.palette)
    implementation(libs.material.kolor)
    api(libs.coil.compose)
    implementation(libs.coil.gif)

    implementation(libs.androidx.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)

    testImplementation(libs.junit4)
}
