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

val hostCompiler = listOf("clang++", "g++").firstOrNull { name ->
    System.getenv("PATH").orEmpty().split(File.pathSeparatorChar).any { directory ->
        File(directory, name).canExecute() || File(directory, "$name.exe").canExecute()
    }
}
val nativeHostTestBinary = layout.buildDirectory.file("native-host-tests/native_host_tests")

val compileNativeHostTests by tasks.registering(Exec::class) {
    group = "verification"
    description = "Compiles the USB engine host tests with clang++ or g++."
    inputs.file("src/test/cpp/native_host_tests.cpp")
    inputs.files(fileTree("src/main/cpp") { include("*.h") })
    outputs.file(nativeHostTestBinary)
    val outputDirectory = nativeHostTestBinary.get().asFile.parentFile
    val compilerFound = hostCompiler != null
    doFirst {
        check(compilerFound) { "nativeHostTest needs clang++ or g++ on PATH" }
        outputDirectory.mkdirs()
    }
    executable = hostCompiler ?: "clang++"
    workingDir = projectDir
    args(
        "-std=c++20", "-O1", "-Wall", "-Wextra",
        "src/test/cpp/native_host_tests.cpp",
        "-o", nativeHostTestBinary.get().asFile.absolutePath,
    )
}

tasks.register<Exec>("nativeHostTest") {
    group = "verification"
    description = "Runs the USB engine host tests."
    dependsOn(compileNativeHostTests)
    executable = nativeHostTestBinary.get().asFile.absolutePath
}
