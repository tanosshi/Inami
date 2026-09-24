plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

ksp {
    arg("room.schemaLocation", "${rootProject.projectDir}/core/database/schemas")
}

kotlin {
    jvmToolchain(libs.versions.jvmTarget.get().toInt())

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    android {
        namespace = "com.tanos.inami.shared"
        compileSdk = libs.versions.compileSdk.get().toInt()
        minSdk = libs.versions.minSdk.get().toInt()
    }

    jvm()

    sourceSets {
        val commonMain by getting
        val jvmCommon by creating {
            dependsOn(commonMain)
        }
        val androidMain by getting {
            dependsOn(jvmCommon)
            dependencies {
                implementation(libs.androidx.core.ktx)
            }
        }
        val jvmMain by getting {
            dependsOn(jvmCommon)
        }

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
            implementation(libs.paging.compose)
            api(libs.javax.inject)
            implementation(libs.sqlite.bundled)
            implementation(libs.material.kolor)
            implementation(libs.serialization.json)
        }
        
        jvmCommon.dependencies {
            implementation(libs.retrofit)
            implementation(libs.retrofit.kotlinx.serialization)
            implementation(libs.newpipe.extractor)
            api(libs.okhttp)
            implementation(libs.ktor.server.core)
            implementation(libs.ktor.server.cio)
            implementation(libs.ktor.server.websockets)
            implementation(libs.ktor.server.content.negotiation)
            implementation(libs.ktor.server.status.pages)
            implementation(libs.ktor.serialization.json)
        }

        jvmTest.dependencies {
            implementation(libs.junit4)
            implementation(libs.lifecycle.viewmodel.compose)
            implementation(libs.nav3.runtime)
            implementation(libs.okhttp.mockwebserver)
            implementation(libs.ktor.server.test.host)
        }

        jvmMain.dependencies {
            implementation(libs.jmdns)
            implementation(libs.jaudiotagger)
            implementation(libs.vlcj)
            implementation(libs.okhttp)
            implementation(libs.newpipe.extractor)
            implementation(libs.jna.platform)
            implementation("org.json:json:20240303")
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
