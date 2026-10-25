import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Guards the Google Play build: no provider module or extractor library on its runtime classpath, and none of
 * their code or endpoints in its dex, even if something was moved into a shared module by mistake.
 */
abstract class VerifyPlayBuildTask : DefaultTask() {

    @get:Input
    abstract val componentIds: ListProperty<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dexFiles: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        val problems = mutableListOf<String>()
        componentIds.get().forEach { id ->
            BANNED_COMPONENTS.firstOrNull { it in id }?.let { problems += "dependency $id ($it)" }
        }
        val dex = dexFiles.files.filter { it.isFile && it.extension == "dex" }
        if (dex.isEmpty()) problems += "no dex files found to check"
        dex.forEach { file ->
            val bytes = file.readBytes()
            BANNED_DEX_STRINGS.filter { needle -> bytes.contains(needle.encodeToByteArray()) }
                .forEach { problems += "${file.name} contains \"$it\"" }
        }
        if (problems.isNotEmpty()) {
            throw GradleException("The play build contains code it must not ship:\n" + problems.joinToString("\n") { "  - $it" })
        }
        logger.lifecycle("verifyPlayBuild: ${componentIds.get().size} dependencies and ${dex.size} dex files are clean")
    }

    private fun ByteArray.contains(needle: ByteArray): Boolean {
        if (needle.isEmpty() || needle.size > size) return false
        val first = needle[0]
        outer@ for (i in 0..size - needle.size) {
            if (this[i] != first) continue
            for (j in 1 until needle.size) if (this[i + j] != needle[j]) continue@outer
            return true
        }
        return false
    }

    private companion object {
        val BANNED_COMPONENTS = listOf(
            ":provider:",
            "teamnewpipe",
            "NewPipeExtractor",
            "youtubedl-android",
            "yausername",
        )
        val BANNED_DEX_STRINGS = listOf(
            "Lorg/schabi/newpipe/",
            "Lcom/yausername/",
            "/network/soulseek/",
            "/network/ytdlp/",
            "/network/potoken/",
            "/network/invidious/",
            "/network/newpipe/",
            "youtubei.googleapis.com",
            "music.youtube.com/youtubei",
            "slsknet.org",
            "apic-desktop.musixmatch.com",
            "translate_a/single",
            "translate.googleapis.com",
            "api-v2.soundcloud.com",
            "music.163.com",
            "c.y.qq.com",
            "krcs.kugou.com",
            "genius.com/api",
            "lrc.red",
            "bandcamp.com",
            "mozhi",
        )
    }
}
