plugins {
    id("inami.android.library")
    id("inami.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.tanos.inami.metadata"

    testOptions {
        unitTests.all {
            it.testLogging {
                events("passed", "skipped", "failed")
                showStandardStreams = true
            }
        }
    }
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:network"))
    // :core:data depends on :core:metadata (api), so we must NOT depend on :core:data here
    implementation(project(":core:database"))

    implementation(libs.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    // jaudiotagger: reflective tag read/write (R8 keep rules live in :app/proguard-rules.pro).
    implementation(libs.jaudiotagger)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.palette)

    implementation(libs.work.runtime)
    implementation(libs.hilt.work)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)


    testImplementation(libs.junit4)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.work.testing)
}
