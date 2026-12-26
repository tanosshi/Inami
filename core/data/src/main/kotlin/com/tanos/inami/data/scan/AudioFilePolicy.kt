package com.tanos.inami.data.scan

internal const val MIN_AUDIO_FILE_SIZE_BYTES = 1_024L

internal fun isScannableAudioFile(
    name: String?,
    mimeType: String?,
    sizeBytes: Long,
): Boolean {
    if (sizeBytes < MIN_AUDIO_FILE_SIZE_BYTES) return false

    val extension = name
        ?.substringAfterLast('.', missingDelimiterValue = "")
        ?.lowercase()
        .orEmpty()
    if (extension in PLAYLIST_EXTENSIONS || mimeType?.lowercase() in PLAYLIST_MIME_TYPES) {
        return false
    }

    return mimeType?.startsWith("audio/", ignoreCase = true) == true ||
        extension in AUDIO_EXTENSIONS
}

/** Android calls every Ogg file audio/ogg, so Opus would pass for Vorbis. */
internal fun audioMimeType(name: String, mimeType: String?): String? =
    if (mimeType.equals("audio/ogg", ignoreCase = true) && name.endsWith(".opus", ignoreCase = true)) "audio/opus" else mimeType

private val AUDIO_EXTENSIONS = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "wma", "dsf", "dff")
private val PLAYLIST_EXTENSIONS = setOf("m3u", "m3u8")
private val PLAYLIST_MIME_TYPES = setOf(
    "audio/mpegurl",
    "audio/x-mpegurl",
    "application/mpegurl",
    "application/vnd.apple.mpegurl",
)
