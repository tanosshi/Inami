plugins {
    id("inami.android.library")
    id("inami.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.tanos.inami.network"

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))

    implementation(libs.coroutines.android)
    implementation(libs.bundles.network)
    implementation(libs.security.crypto)

    // Reflection-heavy extractor stack (R8 keep rules live in :app/proguard-rules.pro).
    // youtubedl-android resolves via Maven Central; NewPipeExtractor via JitPack.
    implementation(libs.bundles.extractors)

    testImplementation(libs.junit4)
    testImplementation(libs.coroutines.test)
}
