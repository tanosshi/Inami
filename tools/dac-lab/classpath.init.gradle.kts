// Writes the unit-test classpath of :core:external-audio, so the lab can run outside Gradle without touching the build.
allprojects {
    if (path == ":core:external-audio") {
        tasks.register("dacLabClasspath") {
            dependsOn("compileDebugUnitTestKotlin")
            val output = layout.buildDirectory.file("dac-lab/classpath.txt")
            val classpath = files(provider { tasks.named<Test>("testDebugUnitTest").get().classpath })
            inputs.files(classpath)
            outputs.file(output)
            doLast { output.get().asFile.writeText(classpath.files.filter(File::exists).joinToString("\n") { it.invariantSeparatorsPath }) }
        }
    }
}
