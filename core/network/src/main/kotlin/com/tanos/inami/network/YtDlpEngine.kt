package com.tanos.inami.network

interface YtDlpEngine {
    val isInitialized: Boolean

    /** Idempotent, off-main-thread init of the yt-dlp/FFmpeg/aria2c native runtime. */
    suspend fun init(): YtDlpResult<Unit>

    /** Replaces the yt-dlp binary with the latest stable release, or the latest nightly build when [nightly]. */
    suspend fun selfUpdate(nightly: Boolean = false): YtDlpResult<String>

    suspend fun version(): String?

    suspend fun getInfo(sourceUrl: String): YtDlpResult<YtDlpInfo>

    /** Loads playlist metadata without resolving or downloading each entry. */
    suspend fun getFlatPlaylist(
        sourceUrl: String,
        cookieHeader: String? = null,
    ): YtDlpResult<List<YtDlpPlaylistEntry>> =
        YtDlpResult.Err("Playlist metadata is not supported by this engine")

    suspend fun download(
        sourceUrl: String,
        outputDir: String,
        processId: String,
        audioFormat: String,
        embedThumbnail: Boolean,
        onProgress: (progress: Float, etaSeconds: Long, line: String) -> Unit,
    ): YtDlpResult<String>

    fun cancel(processId: String)
}

data class YtDlpInfo(
    val url: String?,
    val title: String?,
    val uploader: String?,
    val durationSec: Long?,
    val audioBitrateKbps: Int?,
    val audioCodec: String?,
    val thumbnailUrl: String?,
    /** Headers yt-dlp says [url] must be fetched with; they depend on which YouTube client produced it. */
    val httpHeaders: Map<String, String> = emptyMap(),
)

data class YtDlpPlaylistEntry(
    val id: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val durationSec: Long? = null,
    val thumbnailUrl: String? = null,
)

sealed interface YtDlpResult<out T> {
    data class Ok<T>(val value: T) : YtDlpResult<T>
    data class Err(val message: String, val cause: Throwable? = null) : YtDlpResult<Nothing>
}
