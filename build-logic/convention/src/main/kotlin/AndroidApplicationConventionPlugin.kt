import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        with(pluginManager) {
            apply("com.android.application")
            // AGP 9 built-in Kotlin compiles Kotlin sources; KSP >= 2.3.6 (new scheme) is compatible
            // with it, so org.jetbrains.kotlin.android must NOT be applied.
        }

        extensions.configure<ApplicationExtension> {
            configureKotlinAndroid(this)
            defaultConfig {
                targetSdk = catalogVersion("targetSdk").toInt()
                versionCode = catalogVersion("inamiVersionCode").toInt()
                versionName = catalogVersion("inamiVersionName")
            }
        }
    }
}
