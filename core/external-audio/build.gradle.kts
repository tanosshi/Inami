plugins {
    id("inami.android.library")
    id("inami.android.hilt")
}

android {
    namespace = "com.tanos.inami.externalaudio"

    defaultConfig {
        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++20", "-Wall", "-Wextra", "-Werror=return-type")
                // soxr's CMake predates the policy floor of newer CMake releases.
                arguments += "-DCMAKE_POLICY_VERSION_MINIMUM=3.5"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))
    implementation(libs.coroutines.android)

    testImplementation(libs.junit4)
}
