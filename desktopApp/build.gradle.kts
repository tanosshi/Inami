import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.gradle.api.tasks.Sync

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(libs.versions.jvmTarget.get().toInt())
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.coroutines.swing)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.nav3.runtime)
    implementation(libs.coil.compose)
}

val vlcHome = providers.environmentVariable("INAMI_VLC_HOME")
    .orElse("C:/Program Files/VideoLAN/VLC")
val prepareVlcResources by tasks.registering(Sync::class) {
    val source = file(vlcHome.get())
    from(source)
    exclude("plugins/plugins.dat")
    into(layout.buildDirectory.dir("packaging-resources/windows/vlc"))
    doFirst {
        require(source.resolve("libvlc.dll").isFile) {
            "VLC 3.x was not found at $source. Set INAMI_VLC_HOME before packaging."
        }
    }
}

tasks.matching {
    it.name.startsWith("package") ||
        it.name.contains("Distributable") ||
        it.name.contains("RuntimeImage") ||
        it.name == "prepareAppResources"
}.configureEach {
    dependsOn(prepareVlcResources)
}

compose.desktop {
    application {
        mainClass = "com.tanos.inami.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Inami"
            packageVersion = "0.1.0"
            appResourcesRootDir.set(layout.buildDirectory.dir("packaging-resources"))
        }
    }
}
