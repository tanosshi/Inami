import java.util.Properties

plugins {
    id("inami.android.application")
    id("inami.android.compose")
    id("inami.android.hilt")
    alias(libs.plugins.baselineprofile)
    alias(libs.plugins.aboutlibraries.android)
}

android {
    namespace = "com.tanos.inami"

    defaultConfig {
        applicationId = "com.tanos.inami"
        testInstrumentationRunner = "com.tanos.inami.HiltTestRunner"
        buildConfigField("boolean", "PERF_DIAGNOSTICS", "false")
        buildConfigField("boolean", "TESTERS_BUILD", "false")
    }

    buildFeatures {
        buildConfig = true
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            isUniversalApk = true
        }
    }

    androidResources {
        noCompress += "opus"
    }

    flavorDimensions += "distribution"
    productFlavors {
        // Google Play: a local music player. No streaming, downloads or scraping code is compiled in.
        create("play") {
            dimension = "distribution"
        }
        // GitHub Releases: everything, including the :provider:* modules.
        create("full") {
            dimension = "distribution"
            applicationIdSuffix = ".full"
        }
    }

    val keystoreFile = rootProject.file("keystore.properties")
    val releaseSigning = if (keystoreFile.exists()) {
        val props = Properties().apply { keystoreFile.inputStream().use(::load) }
        signingConfigs.create("release") {
            storeFile = file(props.getProperty("storeFile"))
            storePassword = props.getProperty("storePassword")
            keyAlias = props.getProperty("keyAlias")
            keyPassword = props.getProperty("keyPassword")
        }
    } else {
        null
    }

    buildTypes {
        release {
            signingConfig = releaseSigning
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        create("releaseClone") {
            initWith(getByName("release"))
            applicationIdSuffix = ".release"
            matchingFallbacks += "release"
        }
        debug {
            isMinifyEnabled = false
        }
        create("benchmarkRelease") {
            signingConfig = signingConfigs.getByName("debug")
        }
        create("nonMinifiedRelease") {
            signingConfig = signingConfigs.getByName("debug")
        }
        // tools/perfscope build; debug-signed so it installs over a debug build without losing data.
        create("perf") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            isProfileable = true
            matchingFallbacks += "release"
            proguardFile("proguard-perf.pro")
            val diagnostics = providers.gradleProperty("inami.perfDiagnostics").orNull?.toBoolean() ?: true
            buildConfigField("boolean", "PERF_DIAGNOSTICS", diagnostics.toString())
        }
        // Testers release (fullQa only; AGP forbids build types named test*): a minified, shareable full build with perf loggers and the Performance lab.
        // Own app id, so its generated library never touches a daily install.
        create("qa") {
            initWith(getByName("release"))
            signingConfig = releaseSigning ?: signingConfigs.getByName("debug")
            applicationIdSuffix = ".testers"
            versionNameSuffix = "-testers"
            isProfileable = true
            matchingFallbacks += "release"
            proguardFile("proguard-perf.pro")
            buildConfigField("boolean", "PERF_DIAGNOSTICS", "true")
            buildConfigField("boolean", "TESTERS_BUILD", "true")
        }
    }
}

baselineProfile {
    automaticGenerationDuringBuild = false
    dexLayoutOptimization = true
}

// The yt-dlp the full build ships. Bump both together: the checksum is the release's SHA2-256SUMS entry for "yt-dlp".
val bundleYtDlp = tasks.register<BundleYtDlpTask>("bundleYtDlp") {
    description = "Downloads and verifies the yt-dlp release the full build ships."
    group = "build"
    version.set("2026.10.26")
    sha256.set("e51e69e89489f199530f13d32a4342da3ddb2cf34842f364603a066db05afbf3")
    cacheDir.set(File(gradle.gradleUserHomeDir, "caches/inami-ytdlp"))
    outputDir.set(layout.buildDirectory.dir("generated/ytdlp/res"))
}

androidComponents {
    beforeVariants(selector().withBuildType("qa").withFlavor("distribution" to "play")) { it.enable = false }
    // yt-dlp ships Python as zipped .so files that must be extracted to disk, so only the full build needs legacy packaging.
    onVariants(selector().withFlavor("distribution" to "full")) { variant ->
        variant.packaging.jniLibs.useLegacyPackaging.set(true)
        variant.packaging.jniLibs.keepDebugSymbols.add("**/*.zip.so")
        variant.sources.res?.addGeneratedSourceDirectory(bundleYtDlp, BundleYtDlpTask::outputDir)
    }
    // launchPlayDebug / launchFullDebug back the "play" and "full" run configurations, independent of the selected build variant.
    onVariants(selector().withBuildType("debug")) { variant ->
        val variantName = variant.name.replaceFirstChar(Char::uppercase)
        val adb = sdkComponents.adb
        val appId = variant.applicationId
        tasks.register<Exec>("launch$variantName") {
            group = "install"
            description = "Installs the ${variant.name} build and opens it on the connected device."
            dependsOn("install$variantName")
            doFirst { executable = adb.get().asFile.absolutePath }
            argumentProviders.add(
                CommandLineArgumentProvider {
                    listOf("shell", "monkey", "-p", appId.get(), "-c", "android.intent.category.LAUNCHER", "1")
                },
            )
        }
    }
    onVariants(selector().withBuildType("qa").withFlavor("distribution" to "full")) { variant ->
        val variantName = variant.name.replaceFirstChar(Char::uppercase)
        val adb = sdkComponents.adb
        val appId = variant.applicationId
        tasks.register<Exec>("launch$variantName") {
            group = "install"
            description = "Installs the ${variant.name} build and opens it on the connected device."
            dependsOn("install$variantName")
            doFirst { executable = adb.get().asFile.absolutePath }
            argumentProviders.add(
                CommandLineArgumentProvider {
                    listOf("shell", "monkey", "-p", appId.get(), "-c", "android.intent.category.LAUNCHER", "1")
                },
            )
        }
    }
}

val verifyPlayBuild = tasks.register<VerifyPlayBuildTask>("verifyPlayBuild") {
    description = "Fails when a provider module, extractor library or provider code reaches the play release."
    group = "verification"
    componentIds.set(
        configurations.named("playReleaseRuntimeClasspath").map { config ->
            config.incoming.resolutionResult.allComponents.map { it.id.displayName }
        },
    )
    dexFiles.from(fileTree(layout.buildDirectory.dir("intermediates/dex/playRelease")) { include("**/*.dex") })
    manifestFiles.from(fileTree(layout.buildDirectory.dir("intermediates/merged_manifest/playRelease")) { include("**/AndroidManifest.xml") })
    dependsOn("minifyPlayReleaseWithR8", "processPlayReleaseMainManifest")
}

tasks.matching { it.name == "packagePlayRelease" || it.name == "packagePlayReleaseBundle" }.configureEach {
    dependsOn(verifyPlayBuild)
}

dependencies {

    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:database"))
    implementation(project(":core:data"))
    implementation(project(":core:playback"))
    implementation(project(":core:remote"))
    implementation(project(":core:ambience"))
    implementation(project(":core:metadata"))
    implementation(project(":core:network"))
    implementation(project(":core:provider-api"))
    "fullImplementation"(project(":provider:soulseek"))
    "fullImplementation"(project(":provider:soundcloud"))
    "fullImplementation"(project(":provider:youtube"))
    "fullImplementation"(project(":provider:scrapers"))
    "fullImplementation"(libs.zxing.android.embedded)

    implementation(project(":feature:shell"))
    implementation(project(":feature:player"))
    implementation(project(":feature:library"))
    implementation(project(":feature:lyrics"))
    implementation(project(":feature:streaming"))
    implementation(project(":feature:profile"))
    implementation(project(":feature:widget"))

    implementation(libs.activity.compose)
    implementation(libs.bundles.nav3)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.hilt.work)
    ksp(libs.hilt.compiler)
    implementation(libs.work.runtime)
    implementation(libs.profile.installer)
    baselineProfile(project(":baselineprofile"))
    implementation(libs.coil.compose)
    debugImplementation(libs.compose.runtime.tracing)
    "perfImplementation"(libs.compose.runtime.tracing)
    "qaImplementation"(libs.compose.runtime.tracing)
    implementation(libs.coil.network.okhttp)

    testImplementation(libs.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
}

tasks.register("installFullDebugPhone") {
    group = "install"
    description = "Install and launch the full debug APK on the physical S24+ only"
    dependsOn("assembleFullDebug")
    val localPropsFile = layout.projectDirectory.file("../local.properties")
    val apkDir = layout.buildDirectory.dir("outputs/apk/full/debug")
    doLast {
        val localProps = Properties().apply {
            localPropsFile.asFile.inputStream().use { load(it) }
        }
        val adb = File(localProps.getProperty("sdk.dir"), "platform-tools/adb.exe")

        fun adb(vararg args: String): String {
            val proc = ProcessBuilder(adb.absolutePath, *args).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            proc.waitFor()
            if (proc.exitValue() != 0) throw GradleException("adb ${args.joinToString(" ")} failed:\n$out")
            return out
        }

        val devicesOut = adb("devices", "-l")
        val serial = devicesOut.lineSequence()
            .map { it.split(Regex("\\s+")) }
            .firstOrNull { cols -> cols.size >= 3 && cols[1] == "device" && cols.any { it == "model:SM_S926B" } }
            ?.first()
            ?: throw GradleException("No physical S24+ (SM-S926B) connected. adb output:\n$devicesOut")

        val apk = apkDir.get().asFile.listFiles { f -> f.name.startsWith("app-full-arm64") && f.extension == "apk" }?.single()
            ?: throw GradleException("app-full-arm64-v8a-debug.apk not found in $apkDir")

        adb("-s", serial, "install", "-r", apk.absolutePath)
        adb("-s", serial, "shell", "monkey", "-p", "com.tanos.inami.full", "1")
    }
}
