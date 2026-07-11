plugins {
    id("inami.android.library")
    id("inami.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

val lastFmApiKey = providers.gradleProperty("lastfm.apiKey")
    .orElse(providers.gradleProperty("INAMI_LASTFM_API_KEY"))
    .orElse(providers.environmentVariable("INAMI_LASTFM_API_KEY"))
    .getOrElse("")
val lastFmSharedSecret = providers.gradleProperty("lastfm.sharedSecret")
    .orElse(providers.gradleProperty("INAMI_LASTFM_SHARED_SECRET"))
    .orElse(providers.environmentVariable("INAMI_LASTFM_SHARED_SECRET"))
    .getOrElse("")

android {
    namespace = "com.tanos.inami.network"

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        buildConfigField("String", "LASTFM_API_KEY", "\"$lastFmApiKey\"")
        buildConfigField("String", "LASTFM_SHARED_SECRET", "\"$lastFmSharedSecret\"")
    }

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
