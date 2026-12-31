import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

internal val Project.libs: VersionCatalogsExtension
    get() = extensions.getByType<VersionCatalogsExtension>()

internal fun Project.catalogVersion(alias: String): String =
    libs.named("libs").findVersion(alias).get().requiredVersion

internal fun Project.configureKotlinAndroid(
    commonExtension: CommonExtension,
) {
    commonExtension.apply {
        compileSdk = catalogVersion("compileSdk").toInt()
        compileSdkMinor = catalogVersion("compileSdkMinor").toInt()
        // AGP 9: CommonExtension exposes only getters; the defaultConfig { } / compileOptions { }
        defaultConfig.minSdk = catalogVersion("minSdk").toInt()
        compileOptions.sourceCompatibility = JavaVersion.VERSION_21
        compileOptions.targetCompatibility = JavaVersion.VERSION_21
        // NewPipe Extractor calls Java functions that Android has only since version 13.
        compileOptions.isCoreLibraryDesugaringEnabled = true
    }
    dependencies.add("coreLibraryDesugaring", libs.named("libs").findLibrary("desugar-jdk-libs-nio").get())

    configureKotlin()
}

private fun Project.configureKotlin() {
    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }
}
