package com.tanos.inami.network

interface YtDlpEngine {
    val isInitialized: Boolean

    /** Idempotent, off-main-thread init of the yt-dlp/FFmpeg/aria2c native runtime. */
    suspend fun init(): YtDlpResult<Unit>

    suspend fun selfUpdate(): YtDlpResult<String>

    suspend fun version(): String?

    suspend fun getInfo(sourceUrl: String): YtDlpResult<YtDlpInfo>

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
)

sealed interface YtDlpResult<out T> {
    data class Ok<T>(val value: T) : YtDlpResult<T>
    data class Err(val message: String, val cause: Throwable? = null) : YtDlpResult<Nothing>
}
