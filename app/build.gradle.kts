import java.util.Properties

plugins {
    id("inami.android.application")
    id("inami.android.compose")
    id("inami.android.hilt")
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.tanos.inami"

    defaultConfig {
        applicationId = "com.tanos.inami"
        testInstrumentationRunner = "com.tanos.inami.HiltTestRunner"
        buildConfigField("boolean", "PERF_DIAGNOSTICS", "false")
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

    packaging {
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols.add("**/*.zip.so")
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
    }
}

baselineProfile {
    automaticGenerationDuringBuild = false
    dexLayoutOptimization = true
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
    implementation(libs.coil.network.okhttp)

    testImplementation(libs.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
}
