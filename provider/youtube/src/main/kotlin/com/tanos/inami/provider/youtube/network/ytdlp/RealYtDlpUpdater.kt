package com.tanos.inami.provider.youtube.network.ytdlp

import android.content.Context
import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.network.YtDlpAutoResult
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpResult
import com.tanos.inami.network.YtDlpUpdatePhase
import com.tanos.inami.network.YtDlpUpdateState
import com.tanos.inami.network.YtDlpUpdater
import com.tanos.inami.network.YtDlpVersions
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Installs the newest stable yt-dlp from its official GitHub releases. A file is only used when its SHA-256 matches
 * both the digest GitHub reports for the asset and the release's own SHA2-256SUMS, it is a newer version than the one
 * installed, and the installed result reports exactly that version; otherwise the previous copy stays in place. After
 * that both copies may have to play a real song, see [YtDlpCopies.keepTheOneThatPlays].
 */
@Singleton
class RealYtDlpUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val engine: YtDlpEngine,
    private val store: YtDlpBinaryStore,
    private val copies: YtDlpCopies,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : YtDlpUpdater {

    private val _state = MutableStateFlow(YtDlpUpdateState())
    override val state: StateFlow<YtDlpUpdateState> = _state.asStateFlow()

    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private var release: Release? = null

    private data class Release(
        val version: String,
        val binaryUrl: String,
        val sha256: String,
        val size: Long,
        val sumsUrl: String,
    )

    override suspend fun check() = mutex.withLock { withContext(ioDispatcher) { lookForRelease() } }

    override suspend fun update() {
        mutex.withLock { withContext(ioDispatcher) { installFoundRelease(automatic = false) } }
    }

    override suspend fun updateAutomatically(): YtDlpAutoResult = mutex.withLock {
        withContext(ioDispatcher) {
            lookForRelease()
            val found = release
            when {
                found == null -> YtDlpAutoResult.UNREACHABLE
                found.version != store.turnedDownVersion && installFoundRelease(automatic = true) -> YtDlpAutoResult.UPDATED
                else -> YtDlpAutoResult.UNCHANGED
            }
        }
    }

    private fun lookForRelease() {
        prepareRuntime()
        publish(YtDlpUpdatePhase.CHECKING)
        release = null
        val found = try {
            latestRelease()
        } catch (error: Exception) {
            Log.w(TAG, "yt-dlp release check failed", error)
            publish(YtDlpUpdatePhase.FAILED, message = "Couldn't reach GitHub")
            return
        }
        release = found
        publish(
            YtDlpUpdatePhase.IDLE,
            latest = found.version,
            message = if (YtDlpVersions.isNewer(found.version, store.installedVersion)) null else "Up to date",
        )
    }

    /** True when the release [lookForRelease] found is in use afterwards. */
    private suspend fun installFoundRelease(automatic: Boolean): Boolean {
        val target = release?.takeIf { YtDlpVersions.isNewer(it.version, store.installedVersion) } ?: return false
        val dir = store.binary.parentFile ?: return false
        val download = File(dir, DOWNLOAD_NAME)
        return try {
            publish(YtDlpUpdatePhase.DOWNLOADING, progress = 0f)
            // Unpacks the shipped copy first, so there is always one to go back to.
            engine.init()
            downloadBinary(target, download)
            publish(YtDlpUpdatePhase.VERIFYING)
            verify(target, download)
            publish(YtDlpUpdatePhase.INSTALLING)
            val before = copies.current
            val after = YtDlpCopy(target.version, user = true, automatic = automatic)
            copies.install(download, after, ::reportedVersion)
            publish(YtDlpUpdatePhase.TESTING)
            val kept = copies.keepTheOneThatPlays(before, after)
            if (kept) {
                publish(YtDlpUpdatePhase.DONE, message = "Updated to ${target.version}")
            } else {
                publish(YtDlpUpdatePhase.FAILED, message = "${target.version} couldn't play songs, so ${before.version ?: "the old version"} stays")
            }
            kept
        } catch (cancelled: CancellationException) {
            download.delete()
            publish(YtDlpUpdatePhase.IDLE)
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "yt-dlp update failed", error)
            download.delete()
            publish(YtDlpUpdatePhase.FAILED, message = error.message ?: "Update failed")
            false
        }
    }

    override suspend fun restoreBundled() = mutex.withLock {
        withContext(ioDispatcher) {
            val dir = store.binary.parentFile ?: return@withContext
            val copy = File(dir, DOWNLOAD_NAME)
            try {
                publish(YtDlpUpdatePhase.INSTALLING)
                context.resources.openRawResource(com.yausername.youtubedl_android.R.raw.ytdlp).use { input ->
                    copy.outputStream().use(input::copyTo)
                }
                val left = store.installedVersion
                copies.install(copy, YtDlpCopy(store.bundledVersion, user = false), ::reportedVersion)
                copies.dropPrevious()
                // Going back was a choice; the next automatic update must not undo it.
                if (left != store.bundledVersion) store.turnedDownVersion = left
                publish(YtDlpUpdatePhase.DONE, message = "Using the version shipped with the app")
            } catch (cancelled: CancellationException) {
                copy.delete()
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "yt-dlp restore failed", error)
                copy.delete()
                publish(YtDlpUpdatePhase.FAILED, message = "Couldn't restore the shipped version")
            }
        }
    }

    /** Settles which copy is installed (the shipped one or the user's) without starting Python. */
    private fun prepareRuntime() {
        if (!engine.isInitialized) store.syncBundled()
        _state.update {
            it.copy(
                installedVersion = store.installedVersion,
                bundledVersion = store.bundledVersion,
                userInstalled = store.userInstalled,
                automatic = store.automatic,
            )
        }
    }

    private fun latestRelease(): Release {
        val root = fetchText(RELEASES_API).let(json::parseToJsonElement) as? JsonObject
            ?: throw IOException("Unexpected release data")
        if (root.bool("draft") == true || root.bool("prerelease") == true) throw IOException("No stable release")
        val version = root.string("tag_name")?.takeIf { YtDlpVersions.parse(it) != null }
            ?: throw IOException("Unknown release version")
        val assets = (root["assets"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val binary = assets.firstOrNull { it.string("name") == BINARY_ASSET } ?: throw IOException("No yt-dlp file")
        val sums = assets.firstOrNull { it.string("name") == SUMS_ASSET } ?: throw IOException("No checksums")
        val sha256 = binary.string("digest")?.removePrefix("sha256:")?.lowercase()
            ?.takeIf { it.length == SHA256_HEX_LENGTH } ?: throw IOException("No checksum for yt-dlp")
        val size = (binary["size"] as? JsonPrimitive)?.longOrNull?.takeIf { it in 1..MAX_BINARY_BYTES }
            ?: throw IOException("Unexpected yt-dlp size")
        return Release(
            version = version,
            binaryUrl = binary.string("browser_download_url")?.takeIf { it.startsWith(DOWNLOAD_PREFIX) }
                ?: throw IOException("Unexpected download address"),
            sha256 = sha256,
            size = size,
            sumsUrl = sums.string("browser_download_url")?.takeIf { it.startsWith(DOWNLOAD_PREFIX) }
                ?: throw IOException("Unexpected checksum address"),
        )
    }

    private suspend fun downloadBinary(release: Release, target: File) {
        target.delete()
        client.newCall(Request.Builder().url(release.binaryUrl).build()).execute().use { response ->
            if (!response.isSuccessful || !response.request.url.isHttps) throw IOException("Download failed")
            val body = response.body ?: throw IOException("Download failed")
            body.byteStream().use { input -> copyWithProgress(input, target, release.size) }
        }
        if (target.length() != release.size) throw IOException("Download was incomplete")
    }

    private suspend fun copyWithProgress(input: InputStream, target: File, total: Long) {
        val buffer = ByteArray(BUFFER_BYTES)
        var written = 0L
        var lastPublished = 0f
        target.outputStream().use { output ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                written += read
                if (written > total) throw IOException("Download is larger than announced")
                output.write(buffer, 0, read)
                val progress = written.toFloat() / total
                if (progress - lastPublished >= PROGRESS_STEP) {
                    lastPublished = progress
                    _state.update { it.copy(progress = progress) }
                }
            }
            output.fd.sync()
        }
    }

    private fun verify(release: Release, file: File) {
        val actual = sha256Of(file)
        if (actual != release.sha256) throw IOException("Checksum doesn't match GitHub's")
        val listed = fetchText(release.sumsUrl).lineSequence()
            .map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { it.size == 2 && it[1].removePrefix("*") == BINARY_ASSET }
            ?.first()?.lowercase()
        if (listed != actual) throw IOException("Checksum doesn't match the release")
        val header = file.inputStream().use { input -> ByteArray(2).also { input.read(it) } }
        if (!header.contentEquals(SHEBANG)) throw IOException("Not a yt-dlp file")
    }

    private suspend fun reportedVersion(): String? {
        if (engine.init() is YtDlpResult.Err) return null
        val request = YoutubeDLRequest(emptyList<String>()).apply { addOption("--version") }
        return runInterruptible { YoutubeDL.getInstance().execute(request).out.trim() }
    }

    private fun fetchText(url: String): String {
        val request = Request.Builder().url(url).header("Accept", "application/vnd.github+json").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful || !response.request.url.isHttps) throw IOException("HTTP ${response.code}")
            return response.body?.string() ?: throw IOException("Empty response")
        }
    }

    private fun publish(
        phase: YtDlpUpdatePhase,
        latest: String? = _state.value.latestVersion,
        progress: Float? = null,
        message: String? = null,
    ) {
        _state.update {
            it.copy(
                phase = phase,
                latestVersion = latest,
                progress = progress,
                message = message,
                installedVersion = store.installedVersion,
                bundledVersion = store.bundledVersion,
                userInstalled = store.userInstalled,
                automatic = store.automatic,
            )
        }
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    private companion object {
        const val TAG = "YtDlpUpdater"
        const val RELEASES_API = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
        const val DOWNLOAD_PREFIX = "https://github.com/yt-dlp/yt-dlp/releases/download/"
        const val BINARY_ASSET = "yt-dlp"
        const val SUMS_ASSET = "SHA2-256SUMS"
        const val DOWNLOAD_NAME = "yt-dlp.download"
        const val SHA256_HEX_LENGTH = 64
        const val MAX_BINARY_BYTES = 64L * 1024 * 1024
        const val BUFFER_BYTES = 64 * 1024
        const val PROGRESS_STEP = 0.02f
        val SHEBANG = byteArrayOf('#'.code.toByte(), '!'.code.toByte())
    }
}
