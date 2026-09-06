import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.gradle.api.tasks.Sync
import org.gradle.api.file.DuplicatesStrategy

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
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
}

val vlcHome = providers.environmentVariable("INAMI_VLC_HOME")
    .orElse("C:/Program Files/VideoLAN/VLC")
val prepareVlcResources by tasks.registering(Sync::class) {
    val source = file(vlcHome.get())
    from(source)
    exclude("plugins/plugins.dat")
    into(layout.buildDirectory.dir("packaging-resources/windows/vlc"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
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
            it.name == "prepareAppResources" ||
            it.name == "run"
}.configureEach {
    dependsOn(prepareVlcResources)
}

compose.desktop {
    application {
        mainClass = "com.tanos.inami.desktop.MainKt"

        buildTypes.release.proguard {
            isEnabled.set(true)
            optimize.set(false)
            obfuscate.set(false)
            configurationFiles.from(project.file("proguard-rules.pro"))
        }

        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Inami"
            packageVersion = "0.1.0"
            appResourcesRootDir.set(layout.buildDirectory.dir("packaging-resources"))
            jvmArgs += listOf(
                "-Xmx160m",
                "-Xms48m",
                "-XX:MaxMetaspaceSize=96m",
                "-XX:+UseG1GC",
                "-XX:+UseStringDeduplication",
                "-XX:TieredStopAtLevel=1",
                "-Dskiko.fps.enabled=false",
                "-Dskiko.renderApi=OPENGL",
                "-Dskiko.rendering.subpixel=true",
                "-Dsun.java2d.dpiaware=true",
                "-Dsun.java2d.uiScale.enabled=true",
                "-Dawt.useSystemAAFontSettings=lcd_hrgb",
                "-Dswing.aatext=true",
                "-Dsun.java2d.renderer=sun.java2d.marlin.MarlinRenderingEngine"
            )
        }
    }
}

tasks.withType<Copy> {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.withType<Sync> {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.withType<JavaExec> {
    if (name == "run") {
        jvmArgs(
            "-Xmx160m",
            "-Xms48m",
            "-XX:MaxMetaspaceSize=96m",
            "-XX:+UseG1GC",
            "-XX:+UseStringDeduplication",
            "-XX:TieredStopAtLevel=1",
            "-Dskiko.fps.enabled=false",
            "-Dskiko.renderApi=OPENGL",
            "-Dskiko.rendering.subpixel=true",
            "-Dsun.java2d.dpiaware=true",
            "-Dsun.java2d.uiScale.enabled=true",
            "-Dawt.useSystemAAFontSettings=lcd_hrgb",
            "-Dswing.aatext=true",
            "-Dsun.java2d.renderer=sun.java2d.marlin.MarlinRenderingEngine",
            "-Dcompose.application.resources.dir=${layout.buildDirectory.dir("packaging-resources").get().asFile.absolutePath}"
        )
    }
}