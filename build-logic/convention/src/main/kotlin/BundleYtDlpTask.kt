import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

/**
 * Puts a pinned yt-dlp release into the full build as `res/raw/ytdlp`, replacing the older copy youtubedl-android
 * bundles, and records its version for the app. The file is checked against [sha256] before it is used; a verified
 * copy is kept in [cacheDir] so clean builds don't download it again.
 */
abstract class BundleYtDlpTask : DefaultTask() {

    @get:Input
    abstract val version: Property<String>

    @get:Input
    abstract val sha256: Property<String>

    @get:Internal
    abstract val cacheDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun bundle() {
        val version = version.get()
        val expected = sha256.get().lowercase()
        val cached = cacheDir.get().file("yt-dlp-$version").asFile
        if (!cached.exists() || sha256Of(cached) != expected) {
            cached.parentFile.mkdirs()
            val partial = File(cached.parentFile, "${cached.name}.part")
            download("https://github.com/yt-dlp/yt-dlp/releases/download/$version/yt-dlp", partial)
            val actual = sha256Of(partial)
            if (actual != expected) {
                partial.delete()
                throw GradleException("yt-dlp $version checksum is $actual, expected $expected")
            }
            if (!partial.renameTo(cached)) throw GradleException("Couldn't store yt-dlp $version in ${cached.parent}")
        }
        val out = outputDir.get().asFile
        out.deleteRecursively()
        cached.copyTo(File(out, "raw/ytdlp"), overwrite = true)
        File(out, "values/ytdlp_bundle.xml").apply {
            parentFile.mkdirs()
            writeText(
                """
                <?xml version="1.0" encoding="utf-8"?>
                <resources>
                    <string name="inami_ytdlp_bundled_version" translatable="false">$version</string>
                </resources>
                """.trimIndent() + "\n",
            )
        }
    }

    private fun download(url: String, target: File) {
        var address = url
        repeat(MAX_REDIRECTS) {
            val connection = URI(address).toURL().openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            try {
                when (val code = connection.responseCode) {
                    in 300..399 -> {
                        address = connection.getHeaderField("Location") ?: throw GradleException("yt-dlp redirect without target")
                        if (!address.startsWith("https://")) throw GradleException("yt-dlp redirected off HTTPS")
                    }
                    200 -> {
                        connection.inputStream.use { input -> target.outputStream().use(input::copyTo) }
                        return
                    }
                    else -> throw GradleException("yt-dlp download failed with HTTP $code")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw GradleException("yt-dlp download redirected too often")
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val MAX_REDIRECTS = 5
        const val TIMEOUT_MS = 30_000
    }
}
