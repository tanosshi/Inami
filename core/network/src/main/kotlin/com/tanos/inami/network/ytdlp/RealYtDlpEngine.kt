package com.tanos.inami.network.ytdlp

import android.content.Context
import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpInfo
import com.tanos.inami.network.YtDlpResult
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RealYtDlpEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : YtDlpEngine {

    private val initialized = AtomicBoolean(false)

    override val isInitialized: Boolean get() = initialized.get()

    override suspend fun init(): YtDlpResult<Unit> = withContext(ioDispatcher) {
        if (initialized.get()) return@withContext YtDlpResult.Ok(Unit)
        runCatchingEngine("init") {
            YoutubeDL.getInstance().init(context)
            FFmpeg.getInstance().init(context)
            // TODO: Aria2c.getInstance().init(context) once the aria2c artifact ABIs are
            initialized.set(true)
        }
    }

    override suspend fun selfUpdate(): YtDlpResult<String> = withContext(ioDispatcher) {
        ensureInit()?.let { return@withContext it }
        runCatchingEngine("selfUpdate") {
            val status = YoutubeDL.getInstance().updateYoutubeDL(context)
            status?.toString() ?: "UP_TO_DATE"
        }
    }

    override suspend fun getInfo(sourceUrl: String): YtDlpResult<YtDlpInfo> =
        withContext(ioDispatcher) {
            ensureInit()?.let { return@withContext it }
            runCatchingEngine("getInfo") {
                val request = YoutubeDLRequest(sourceUrl).apply {
                    addOption("-f", "bestaudio/best")
                    addOption("--no-playlist")
                }
                val info = YoutubeDL.getInstance().getInfo(request)
                val formats = info.formats.orEmpty()
                val selected = formats.firstOrNull { it.url != null && it.url == info.url }
                    ?: formats.lastOrNull()
                YtDlpInfo(
                    url = info.url,
                    title = info.title,
                    uploader = info.uploader,
                    durationSec = info.duration.takeIf { it > 0 }?.toLong(),
                    audioBitrateKbps = selected?.abr?.takeIf { it > 0 }?.toInt(),
                    audioCodec = selected?.acodec,
                    thumbnailUrl = info.thumbnail,
                )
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
        ensureInit()?.let { return@withContext it }
        try {
            val request = YoutubeDLRequest(sourceUrl).apply {
                addOption("-x")
                addOption("--audio-format", audioFormat) // mp3 | flac
                addOption("--audio-quality", "0")         // best VBR for mp3
                if (embedThumbnail) addOption("--embed-thumbnail")
                addOption("--continue")                   // resume support
                addOption("--no-overwrites")
                addOption("-o", "$outputDir/%(title)s.%(ext)s")
            }
            val response = YoutubeDL.getInstance().execute(request, processId) { progress, etaSec, line ->
                onProgress(progress, etaSec, line)
            }
            YtDlpResult.Ok(response.out ?: outputDir)
        } catch (cancel: YoutubeDL.CanceledException) {
            YtDlpResult.Err("Download cancelled", cancel)
        } catch (t: Throwable) {
            Log.w(TAG, "yt-dlp download failed for $sourceUrl", t)
            YtDlpResult.Err(t.message ?: "yt-dlp download failed", t)
        }
    }

    override fun cancel(processId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
            .onFailure { Log.w(TAG, "cancel($processId) failed", it) }
    }

    private suspend fun ensureInit(): YtDlpResult.Err? {
        if (initialized.get()) return null
        return when (val r = init()) {
            is YtDlpResult.Ok -> null
            is YtDlpResult.Err -> r
        }
    }

    private inline fun <T> runCatchingEngine(op: String, block: () -> T): YtDlpResult<T> =
        try {
            YtDlpResult.Ok(block())
        } catch (e: YoutubeDLException) {
            Log.w(TAG, "yt-dlp $op failed", e)
            YtDlpResult.Err(e.message ?: "yt-dlp $op failed", e)
        } catch (t: Throwable) {
            // Native/JNI load failures (e.g. missing ABI) surface here; degrade gracefully.
            Log.w(TAG, "yt-dlp $op crashed (native?)", t)
            YtDlpResult.Err(t.message ?: "yt-dlp $op crashed", t)
        }

    private companion object {
        const val TAG = "RealYtDlpEngine"
    }
}
