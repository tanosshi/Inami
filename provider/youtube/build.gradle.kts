plugins {
    id("inami.android.feature")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.tanos.inami.provider.youtube"
}

dependencies {
    implementation(project(":feature:shell"))
    implementation(project(":provider:newpipe"))
    implementation(project(":core:network"))
    implementation(project(":core:metadata"))
    implementation(project(":core:database"))
    implementation(libs.bundles.extractors)
    implementation(libs.bundles.network)
    implementation(libs.okhttp.dnsoverhttps)
    implementation(libs.work.runtime)
    implementation(libs.security.crypto)

    testImplementation(libs.robolectric)
    testImplementation("org.json:json:20240303")
    testImplementation(project(":core:data"))
    testImplementation(project(":feature:library"))
    testImplementation(project(":provider:spotify"))
}

// ./gradlew :provider:youtube:testDebugUnitTest --tests "*SpotifyPlaylistProbeTest*" -PspotifyProbe=<link or id> --rerun
val spotifyProbe = providers.gradleProperty("spotifyProbe")
tasks.withType<Test>().configureEach {
    spotifyProbe.orNull?.let { systemProperty("spotifyProbe", it) }
}
