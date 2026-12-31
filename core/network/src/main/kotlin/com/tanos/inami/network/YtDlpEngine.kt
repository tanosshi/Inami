package com.tanos.inami.network

interface YtDlpEngine {
    val isInitialized: Boolean

    /** Idempotent, off-main-thread init of the yt-dlp/FFmpeg native runtime. */
    suspend fun init(): YtDlpResult<Unit>

    /** [light] asks for a small audio format instead of the best one. */
    suspend fun getInfo(sourceUrl: String, light: Boolean = false): YtDlpResult<YtDlpInfo>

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

    /** [download] without yt-dlp's own lookup: it only transfers and converts an [address] that is already known. */
    suspend fun downloadAddress(
        address: YtDlpAddress,
        outputDir: String,
        processId: String,
        audioFormat: String,
        embedThumbnail: Boolean,
        onProgress: (progress: Float, etaSeconds: Long, line: String) -> Unit,
    ): YtDlpResult<String> = YtDlpResult.Err("Known addresses are not supported by this engine")

    fun cancel(processId: String)

    companion object {
        /** Starts the line that tells [download]'s `onProgress` the path of the file, before any of it is loaded. */
        const val FILE_NAME_LINE = "[name] "
    }
}

data class YtDlpAddress(
    val videoId: String,
    val url: String,
    val mimeType: String?,
    /** The headers [url] was made for; YouTube refuses it with others. */
    val httpHeaders: Map<String, String>,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
)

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
