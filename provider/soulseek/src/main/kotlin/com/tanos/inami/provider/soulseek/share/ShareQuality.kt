package com.tanos.inami.provider.soulseek.share

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri

internal object ShareQuality {
    const val MIN_MP3_KBPS = 256
    const val MIN_AAC_KBPS = 256
    const val MIN_OPEN_LOSSY_KBPS = 192

    private val LOSSLESS = setOf("flac", "alac", "ape", "wv", "wav", "aiff", "aif")

    val AUDIO_EXTENSIONS = LOSSLESS + setOf("aac", "m4a", "mp3", "ogg", "opus", "wma")

    fun isLossless(extension: String): Boolean = extension in LOSSLESS

    fun minimumKbps(extension: String): Int? = when (extension) {
        "mp3" -> MIN_MP3_KBPS
        "aac", "m4a" -> MIN_AAC_KBPS
        "ogg", "opus" -> MIN_OPEN_LOSSY_KBPS
        else -> null
    }

    fun accepts(extension: String, probe: Probe?): Boolean {
        if (isLossless(extension)) return true
        val minimum = minimumKbps(extension) ?: return false
        return probe != null && probe.kbps >= minimum
    }

    data class Probe(val kbps: Int, val seconds: Int)

    fun probe(context: Context, location: String): Probe? {
        val retriever = MediaMetadataRetriever()
        return try {
            if (location.startsWith("content://")) retriever.setDataSource(context, Uri.parse(location)) else retriever.setDataSource(location)
            val bitsPerSecond = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            val millis = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            Probe((bitsPerSecond / 1000L).toInt(), (millis / 1000L).toInt())
        } catch (error: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    const val ATTRIBUTE_BITRATE = 0
    const val ATTRIBUTE_DURATION = 1

    fun attributes(probe: Probe?): IntArray = when {
        probe == null || probe.kbps <= 0 -> IntArray(0)
        probe.seconds > 0 -> intArrayOf(ATTRIBUTE_BITRATE, probe.kbps, ATTRIBUTE_DURATION, probe.seconds)
        else -> intArrayOf(ATTRIBUTE_BITRATE, probe.kbps)
    }
}
