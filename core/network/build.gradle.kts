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
}

dependencies {
    api(project(":core:model"))

    implementation(project(":core:common"))

    implementation(libs.coroutines.android)
    implementation(libs.bundles.network)
    implementation(libs.security.crypto)

    implementation(libs.javax.inject)

    testImplementation(libs.junit4)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation("org.json:json:20240303")
    testImplementation(libs.coroutines.test)
}
