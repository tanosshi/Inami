plugins {
    id("inami.android.library")
    id("inami.android.hilt")
    id("inami.android.room")
}

android {
    namespace = "com.tanos.inami.database"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))

    implementation(libs.coroutines.android)
    implementation(libs.datastore.preferences)

    testImplementation(libs.junit4)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.androidx.junit)
}
