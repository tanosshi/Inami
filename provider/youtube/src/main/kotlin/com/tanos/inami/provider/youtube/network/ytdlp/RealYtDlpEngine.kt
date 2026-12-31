package com.tanos.inami.provider.youtube.network.ytdlp

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.network.LIGHT_STREAM_KBPS
import com.tanos.inami.network.YtDlpAddress
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpInfo
import com.tanos.inami.network.YtDlpPlaylistEntry
import com.tanos.inami.network.YtDlpResult
import com.tanos.inami.network.http.NetworkAccessPolicy
import com.tanos.inami.provider.youtube.network.potoken.PoTokenMinter
import com.tanos.inami.provider.youtube.network.potoken.SessionPoToken
import com.tanos.inami.provider.youtube.network.potoken.ytDlpPoTokenExtractorArgs
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.tanos.inami.provider.youtube.network.http.YouTubeDns
import com.tanos.inami.provider.youtube.network.recovery.YouTubeHealth
import com.yausername.youtubedl_android.YoutubeDLRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

@Singleton
class RealYtDlpEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val requestOptionsProvider: YtDlpRequestOptionsProvider,
    private val networkAccessPolicy: NetworkAccessPolicy,
    private val poTokenMinter: PoTokenMinter,
    private val binaryStore: YtDlpBinaryStore,
    private val health: YouTubeHealth,
) : YtDlpEngine {

    private val youtubeDlInitialized = AtomicBoolean(false)
    private val ffmpegInitialized = AtomicBoolean(false)
    private val youtubeDlInitLock = Any()
    private val ffmpegInitLock = Any()
    private val youtubeCookieLock = Any()

    override val isInitialized: Boolean
        get() = youtubeDlInitialized.get() && ffmpegInitialized.get()

    override suspend fun init(): YtDlpResult<Unit> = withContext(ioDispatcher) {
        ensureYoutubeDl()?.let { return@withContext it }
        ensureFfmpeg()?.let { return@withContext it }
        YtDlpResult.Ok(Unit)
    }

    override suspend fun getInfo(sourceUrl: String, light: Boolean): YtDlpResult<YtDlpInfo> =
        withContext(ioDispatcher) {
            offlineError()?.let { return@withContext it }
            Log.i(TAG, "yt-dlp getInfo starting")
            logYtDlpOperation("getInfo", sourceUrl) {
                val initError = ensureYoutubeDl()
                if (initError != null) {
                    initError
                } else {
                    val requestOptions = currentRequestOptions()
                    // Signed out first: once cookies are passed yt-dlp drops every client that cannot carry them, visionos
                    // included, and visionos is the YouTube client still served without a PO token.
                    withYouTubeAuthFallback(sourceUrl, requestOptions, preferCookies = false) { useCookies, poToken ->
                        runCatchingEngine("getInfo") {
                            val request = YoutubeDLRequest(sourceUrl).apply {
                                addOption("-f", if (light) LIGHT_FORMAT else "bestaudio/best")
                                addOption("--no-playlist")
                                applyRequestOptions(sourceUrl, requestOptions, useCookies, poToken)
                            }
                            // Interruptible: a resolve that lost its race interrupts the wait, and the library then
                            // destroys the yt-dlp process instead of letting it run to the end.
                            val info = runInterruptible { YoutubeDL.getInstance().getInfo(request) }
                            val formats = info.formats.orEmpty()
                            val selected = formats.firstOrNull { it.url != null && it.url == info.url }
                                ?: formats.lastOrNull()
                            YtDlpInfo(
                                url = info.url,
                                title = info.title,
                                uploader = info.uploader,
                                durationSec = info.duration.takeIf { it > 0 }?.toLong(),
                                audioBitrateKbps = selected?.abr?.takeIf { it > 0 },
                                audioCodec = selected?.acodec,
                                thumbnailUrl = info.thumbnail,
                                httpHeaders = (info.httpHeaders ?: selected?.httpHeaders).orEmpty(),
                            )
                        }
                    }
                }
            }
        }

    override suspend fun getFlatPlaylist(
        sourceUrl: String,
        cookieHeader: String?,
    ): YtDlpResult<List<YtDlpPlaylistEntry>> = withContext(ioDispatcher) {
        offlineError()?.let { return@withContext it }
        logYtDlpOperation("getFlatPlaylist", sourceUrl) {
            val initError = ensureYoutubeDl()
            if (initError != null) {
                initError
            } else {
                val requestOptions = currentRequestOptions()
                runCatchingEngine("getFlatPlaylist") {
                    val request = YoutubeDLRequest(sourceUrl).apply {
                        addOption("--flat-playlist")
                        addOption("--dump-single-json")
                        addOption("--ignore-errors")
                        if (!cookieHeader.isNullOrBlank()) addOption("--add-header", "Cookie:$cookieHeader")
                        applyRequestOptions(sourceUrl, requestOptions, useCookies = true, poToken = null)
                    }
                    val output = YoutubeDL.getInstance().execute(request).out.orEmpty()
                    val root = playlistJson.parseToJsonElement(output) as? JsonObject
                        ?: error("yt-dlp returned invalid playlist data")
                    (root["entries"] as? JsonArray).orEmpty().mapNotNull { element ->
                        val entry = element as? JsonObject ?: return@mapNotNull null
                        val id = entry.string("id") ?: entry.string("url") ?: return@mapNotNull null
                        val title = entry.string("title") ?: return@mapNotNull null
                        YtDlpPlaylistEntry(
                            id = id,
                            title = title,
                            artist = entry.string("artist") ?: entry.string("channel") ?: entry.string("uploader"),
                            album = entry.string("album"),
                            durationSec = (entry["duration"] as? JsonPrimitive)?.longOrNull,
                            thumbnailUrl = entry.string("thumbnail")
                                ?: ((entry["thumbnails"] as? JsonArray)?.lastOrNull() as? JsonObject)?.string("url"),
                        )
                    }
                }
            }
        }
    }

    override suspend fun download(
        sourceUrl: String,
        outputDir: String,
        processId: String,
        audioFormat: String,
        embedThumbnail: Boolean,
        onProgress: (progress: Float, etaSeconds: Long, line: String) -> Unit,
    ): YtDlpResult<String> = withContext(ioDispatcher) {
        offlineError()?.let { return@withContext it }
        logYtDlpOperation("download", sourceUrl) {
            val initError = ensureInit()
            if (initError != null) {
                initError
            } else {
                val requestOptions = currentRequestOptions()
                // Signed in first so a linked YouTube Music account keeps its formats; signed out if that session is the
                // one YouTube bot-checks.
                withYouTubeAuthFallback(sourceUrl, requestOptions, preferCookies = true) { useCookies, poToken ->
                    convert(File(outputDir, processId), processId, audioFormat, embedThumbnail, YoutubeDLRequest(sourceUrl), onProgress) {
                        applyRequestOptions(sourceUrl, requestOptions, useCookies, poToken)
                    }
                }
            }
        }
    }

    override suspend fun downloadAddress(
        address: YtDlpAddress,
        outputDir: String,
        processId: String,
        audioFormat: String,
        embedThumbnail: Boolean,
        onProgress: (progress: Float, etaSeconds: Long, line: String) -> Unit,
    ): YtDlpResult<String> = withContext(ioDispatcher) {
        offlineError()?.let { return@withContext it }
        logYtDlpOperation("downloadAddress", address.url) {
            ensureInit() ?: run {
                // Its own folder: another source's half file must not be continued with this one's bytes.
                val folder = File(File(outputDir, processId), "source-${address.url.hashCode()}").apply { mkdirs() }
                val info = File(folder, "info.json").apply { writeText(address.toInfoJson()) }
                convert(folder, processId, audioFormat, embedThumbnail, YoutubeDLRequest(emptyList()), onProgress) {
                    addOption("--load-info-json", info.absolutePath)
                    addOption("--cache-dir", File(context.cacheDir, "yt-dlp/cache").absolutePath)
                    // The address only answers the connection it was made on. The user's own flags are left out: they
                    // are written for YouTube pages, and a format choice among them would match nothing here.
                    if (YouTubeDns.hasIpv4Path()) addOption("--force-ipv4")
                }
            }
        }
    }

    private suspend fun convert(
        folder: File,
        processId: String,
        audioFormat: String,
        embedThumbnail: Boolean,
        request: YoutubeDLRequest,
        onProgress: (progress: Float, etaSeconds: Long, line: String) -> Unit,
        configure: YoutubeDLRequest.() -> Unit,
    ): YtDlpResult<String> = try {
        folder.mkdirs()
        request.apply {
            addOption("-x")
            addOption("--audio-format", audioFormat) // mp3 | flac
            addOption("--audio-quality", "0")         // best VBR for mp3
            addOption("--embed-metadata")
            if (embedThumbnail) addOption("--embed-thumbnail")
            addOption("--continue")                   // resume support
            addOption("--no-overwrites")
            addOption("--no-playlist")
            addOption("--print", "after_move:filepath")
            addOption("--print", "before_dl:${YtDlpEngine.FILE_NAME_LINE}%(_filename)s")
            addOption("-o", "${folder.absolutePath}/%(title)s.%(ext)s")
            configure()
        }
        val response = YoutubeDL.getInstance().execute(request, processId) { progress, etaSec, line ->
            val normalizedProgress = if (progress > 1f) progress / 100f else progress
            onProgress(normalizedProgress.coerceIn(0f, 1f), etaSec, line)
        }
        val reportedFile = response.out
            .lineSequence()
            .map(String::trim)
            .filter(String::isNotBlank)
            .map(::File)
            .lastOrNull { file -> file.isFile && file.extension.equals(audioFormat, ignoreCase = true) }
        val outputFile = reportedFile
            ?: folder.walkTopDown()
                .filter { file -> file.isFile && file.extension.equals(audioFormat, ignoreCase = true) }
                .maxByOrNull(File::lastModified)
            ?: error("yt-dlp completed but produced no .$audioFormat file in ${folder.absolutePath}")
        YtDlpResult.Ok(outputFile.absolutePath)
    } catch (cancel: YoutubeDL.CanceledException) {
        YtDlpResult.Err("Download cancelled", cancel)
    } catch (cancel: CancellationException) {
        cancel(processId)
        throw cancel
    } catch (t: Throwable) {
        Log.w(TAG, "yt-dlp download failed (${t.javaClass.simpleName})")
        YtDlpResult.Err(t.message ?: "yt-dlp download failed", t)
    }

    private suspend fun <T> logYtDlpOperation(
        operation: String,
        sourceUrl: String,
        block: suspend () -> YtDlpResult<T>,
    ): YtDlpResult<T> {
        val startedAt = SystemClock.elapsedRealtime()
        var outcome = "cancelled"
        var error: String? = null
        try {
            val result = block()
            when (result) {
                is YtDlpResult.Ok -> {
                    outcome = "ok"
                    if (isYouTubeSource(sourceUrl)) health.toolWorked()
                    Log.i(TAG, "yt-dlp $operation completed in ${SystemClock.elapsedRealtime() - startedAt}ms")
                }
                is YtDlpResult.Err -> {
                    outcome = "failed"
                    if (isYouTubeSource(sourceUrl)) health.toolFailed(sourceUrl, IOException(result.message, result.cause))
                    val causeName = result.cause?.javaClass?.simpleName
                    error = "yt-dlp $operation failed" + (causeName?.let { " ($it)" } ?: "")
                    Log.w(TAG, "yt-dlp $operation failed in ${SystemClock.elapsedRealtime() - startedAt}ms")
                }
            }
            return result
        } finally {
            val elapsedMs = SystemClock.elapsedRealtime() - startedAt
            val host = ytDlpHost(sourceUrl)
            val screen = PerfDiagnostics.quote(PerfDiagnostics.currentScreen)
            val errorMessage = error
            val errorField = if (errorMessage != null) " error=${PerfDiagnostics.quote(errorMessage)}" else ""
            PerfDiagnostics.event("http") {
                "ms=$elapsedMs ttfbMs=- connectMs=0 dnsMs=- tlsMs=- requestMs=- code=0 bytes=0 sentBytes=0 exchanges=0 " +
                    "protocol=- cache=0 method=GET host=$host httpPath= transport=ytdlp " +
                    "origin=RealYtDlpEngine.$operation module=provider.youtube " +
                    "screen=$screen screenStart=$screen operation=$operation outcome=$outcome" + errorField
            }
        }
    }

    private fun ytDlpHost(sourceUrl: String): String {
        if (sourceUrl.startsWith("ytsearch", ignoreCase = true)) return "search"
        return runCatching { URI(sourceUrl).host?.lowercase() }.getOrNull()?.take(80) ?: "unknown"
    }

    private fun offlineError(): YtDlpResult.Err? = if (networkAccessPolicy.isOffline) {
        YtDlpResult.Err(NetworkAccessPolicy.OFFLINE_MESSAGE)
    } else {
        null
    }

    override fun cancel(processId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
            .onFailure { Log.w(TAG, "cancel($processId) failed", it) }
    }

    private suspend fun ensureInit(): YtDlpResult.Err? {
        if (isInitialized) return null
        return when (val r = init()) {
            is YtDlpResult.Ok -> null
            is YtDlpResult.Err -> r
        }
    }

    private fun ensureYoutubeDl(): YtDlpResult.Err? {
        if (youtubeDlInitialized.get()) return null
        synchronized(youtubeDlInitLock) {
            if (youtubeDlInitialized.get()) return null
            Log.i(TAG, "Initializing yt-dlp runtime")
            return when (val result = runCatchingEngine("yt-dlp init") {
                removeDownloadedYtDlp()
                synchronized(binaryStore.lock) {
                    binaryStore.syncBundled()
                    YoutubeDL.getInstance().init(context)
                }
                youtubeDlInitialized.set(true)
            }) {
                is YtDlpResult.Ok -> null
                is YtDlpResult.Err -> result
            }
        }
    }

    /**
     * Older builds let youtubedl-android's own updater replace yt-dlp, which never checked what it downloaded. It
     * records those downloads under [LIBRARY_VERSION_KEY]; deleting the binary they left makes init extract the copy
     * shipped in the APK again. User updates now go through [RealYtDlpUpdater], which verifies every file.
     */
    private fun removeDownloadedYtDlp() {
        val prefs = context.getSharedPreferences(LIBRARY_PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(LIBRARY_VERSION_KEY)) return
        val downloaded = File(File(context.noBackupFilesDir, LIBRARY_PREFS), "yt-dlp")
        if (downloaded.exists() && !downloaded.deleteRecursively()) return
        prefs.edit().remove(LIBRARY_VERSION_KEY).remove(LIBRARY_VERSION_NAME_KEY).apply()
        Log.i(TAG, "Removed a runtime-downloaded yt-dlp; using the bundled one")
    }

    private fun ensureFfmpeg(): YtDlpResult.Err? {
        if (ffmpegInitialized.get()) return null
        synchronized(ffmpegInitLock) {
            if (ffmpegInitialized.get()) return null
            Log.i(TAG, "Initializing FFmpeg runtime")
            return when (val result = runCatchingEngine("FFmpeg init") {
                FFmpeg.getInstance().init(context)
                ffmpegInitialized.set(true)
            }) {
                is YtDlpResult.Ok -> null
                is YtDlpResult.Err -> result
            }
        }
    }

    private suspend fun currentRequestOptions(): YtDlpRequestOptions =
        try {
            requestOptionsProvider.get()
        } catch (t: Throwable) {
            Log.w(TAG, "Could not load yt-dlp request options", t)
            YtDlpRequestOptions()
        }

    private fun YoutubeDLRequest.applyRequestOptions(
        sourceUrl: String,
        options: YtDlpRequestOptions,
        useCookies: Boolean,
        poToken: SessionPoToken?,
    ) {
        // youtubedl-android passes --no-cache-dir otherwise, so every run re-downloads YouTube's player JS and
        // re-solves its challenges in QuickJS.
        addOption("--cache-dir", File(context.cacheDir, "yt-dlp/cache").absolutePath)
        if (isYouTubeSource(sourceUrl)) {
            if (YouTubeDns.hasIpv4Path()) addOption("--force-ipv4")
            options.youtubeCookieHeader
                ?.takeIf { useCookies && it.isNotBlank() }
                ?.let { addOption("--cookies", prepareYouTubeCookieFile(it).absolutePath) }
            // Signed out only: a token is bound to its visitor, which cookies would replace.
            if (poToken != null && !useCookies) {
                addOption("--extractor-args", ytDlpPoTokenExtractorArgs(poToken))
                addOption("--user-agent", poToken.userAgent)
            }
        }
        addCustomArguments(options.customArguments)
    }

    private suspend fun <T> withYouTubeAuthFallback(
        sourceUrl: String,
        options: YtDlpRequestOptions,
        preferCookies: Boolean,
        block: suspend (useCookies: Boolean, poToken: SessionPoToken?) -> YtDlpResult<T>,
    ): YtDlpResult<T> {
        if (!isYouTubeSource(sourceUrl)) return block(preferCookies, null)
        val canSignIn = !options.youtubeCookieHeader.isNullOrBlank()
        val tried = mutableSetOf<YouTubeAttempt>()
        suspend fun attempt(useCookies: Boolean, poToken: SessionPoToken?): YtDlpResult<T> {
            val signedIn = useCookies && canSignIn
            tried += YouTubeAttempt(signedIn, poToken != null)
            return block(signedIn, poToken)
        }

        val signedOutFirst = !(preferCookies && canSignIn)
        val earlyToken = if (signedOutFirst) poTokenMinter.cachedToken() else null
        var result = attempt(preferCookies, earlyToken)
        if (!result.isBotCheck()) return result
        if (earlyToken != null) poTokenMinter.invalidate(earlyToken.token)

        val token = if (YouTubeAttempt(signedIn = false, withToken = true) in tried) null else poTokenMinter.sessionToken()
        if (token != null) {
            currentCoroutineContext().ensureActive()
            Log.i(TAG, "YouTube bot-checked yt-dlp; retrying signed out with a PO token")
            result = attempt(useCookies = false, poToken = token)
            if (!result.isBotCheck()) return result
            poTokenMinter.invalidate(token.token)
        }
        val next = when {
            canSignIn && YouTubeAttempt(signedIn = true, withToken = false) !in tried -> true
            YouTubeAttempt(signedIn = false, withToken = false) !in tried -> false
            else -> return result
        }
        currentCoroutineContext().ensureActive()
        Log.i(TAG, "YouTube bot-checked yt-dlp; retrying ${if (next) "signed in" else "signed out"}")
        return attempt(useCookies = next, poToken = null)
    }

    private data class YouTubeAttempt(val signedIn: Boolean, val withToken: Boolean)

    private fun YtDlpResult<*>.isBotCheck(): Boolean =
        this is YtDlpResult.Err && BOT_CHECK_MARKERS.any { message.contains(it, ignoreCase = true) }

    private fun prepareYouTubeCookieFile(cookieHeader: String): File = synchronized(youtubeCookieLock) {
        val cookieFile = File(context.cacheDir, "yt-dlp/youtube-auth-cookies.txt")
        cookieFile.parentFile?.mkdirs()
        cookieFile.writeText(youtubeCookieHeaderToNetscape(cookieHeader))
        cookieFile
    }

    private fun isYouTubeSource(sourceUrl: String): Boolean {
        if (sourceUrl.startsWith("ytsearch", ignoreCase = true)) return true
        val host = runCatching { URI(sourceUrl).host?.lowercase() }.getOrNull() ?: return false
        return host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")
    }

    private inline fun <T> runCatchingEngine(op: String, block: () -> T): YtDlpResult<T> =
        try {
            YtDlpResult.Ok(block())
        } catch (e: YoutubeDLException) {
            Log.w(TAG, "yt-dlp $op failed", e)
            YtDlpResult.Err(e.message ?: "yt-dlp $op failed", e)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            // Native/JNI load failures (e.g. missing ABI) surface here; degrade gracefully.
            Log.w(TAG, "yt-dlp $op crashed (native?)", t)
            YtDlpResult.Err(t.message ?: "yt-dlp $op crashed", t)
        }

    private companion object {
        const val TAG = "RealYtDlpEngine"
        const val LIGHT_FORMAT = "bestaudio[abr<=$LIGHT_STREAM_KBPS]/worstaudio/best"
        // youtubedl-android's own SharedPreferences file and the keys its updater writes.
        const val LIBRARY_PREFS = "youtubedl-android"
        const val LIBRARY_VERSION_KEY = "dlpVersion"
        const val LIBRARY_VERSION_NAME_KEY = "dlpVersionName"
        val BOT_CHECK_MARKERS = listOf("not a bot", "po token")
    }
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

private val playlistJson = Json { ignoreUnknownKeys = true }
