plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

room {
    schemaDirectory("${rootProject.projectDir}/core/database/schemas")
}

kotlin {
    jvmToolchain(libs.versions.jvmTarget.get().toInt())

    android {
        namespace = "com.tanos.inami.shared"
        compileSdk = libs.versions.compileSdk.get().toInt()
        minSdk = libs.versions.minSdk.get().toInt()
    }

    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.animation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.components.resources)
            implementation(libs.coil.compose)
            implementation(libs.coil.network.okhttp)
            implementation(libs.coroutines.core)
            implementation(libs.lifecycle.viewmodel)
            compileOnly(libs.lifecycle.viewmodel.compose)
            compileOnly(libs.nav3.runtime)
            api(libs.room.runtime)
            api(libs.room.paging)
            api(libs.paging.common)
            implementation(libs.sqlite.bundled)
            implementation(libs.material.kolor)
            implementation(libs.serialization.json)
        }
        jvmTest.dependencies {
            implementation(libs.junit4)
        }
        jvmMain.dependencies {
            implementation(libs.jaudiotagger)
            implementation(libs.vlcj)
            implementation(libs.okhttp)
            implementation(libs.newpipe.extractor)
            implementation(libs.jna.platform)
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "com.tanos.inami.resources"
}

dependencies {
    add("kspAndroid", libs.room.compiler)
    add("kspJvm", libs.room.compiler)
}
