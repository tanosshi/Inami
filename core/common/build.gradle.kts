plugins {
    id("inami.android.library")
}

android {
    namespace = "com.tanos.inami.common"
}

dependencies {
    api(project(":core:model"))

    implementation(libs.coroutines.android)
    implementation(libs.javax.inject)

    testImplementation(libs.junit4)
    testImplementation(libs.coroutines.test)
}
