import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        with(pluginManager) {
            apply("com.android.library")
            // AGP 9 built-in Kotlin compiles Kotlin sources; KSP >= 2.3.6 (new scheme) is compatible
            // with it, so org.jetbrains.kotlin.android must NOT be applied.
        }

        extensions.configure<LibraryExtension> {
            configureKotlinAndroid(this)
            // No per-module consumer ProGuard rules: the reflection-heavy keep rules are consolidated
        }
    }
}
