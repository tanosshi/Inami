plugins {
    id("inami.android.library")
    id("inami.android.hilt")
    id("inami.android.room")
}

android {
    namespace = "com.tanos.inami.database"
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))

    api(libs.room.runtime)
    api(libs.room.paging)
    implementation(libs.sqlite.framework)
    implementation(libs.coroutines.android)
    implementation(libs.datastore.preferences)

    testImplementation(libs.junit4)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.coroutines.test)
}
