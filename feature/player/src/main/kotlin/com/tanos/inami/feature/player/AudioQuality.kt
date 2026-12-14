package com.tanos.inami.feature.player

import androidx.compose.runtime.Immutable
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.model.Song
import com.tanos.inami.model.streamOriginName
import java.util.Locale

@Immutable
data class AudioQuality(
    val codec: String?,
    val lossless: Boolean,
    val dsd: Boolean,
    val bitDepth: Int?,
    val sampleRateHz: Int?,
    val bitrateKbps: Int?,
    val origin: String? = null,
) {
    val hiRes: Boolean get() = dsd || (lossless && (sampleRateHz ?: 0) > 48_000)

    fun label(style: QualityBadgeStyle): String? {
        val quality = when (style) {
            QualityBadgeStyle.HIDDEN -> return null
            QualityBadgeStyle.LOSSLESS -> when {
                hiRes -> "Hi-Res Lossless"
                lossless -> "Lossless"
                else -> null
            }
            QualityBadgeStyle.DETAILED -> detailedLabel()
        }
        return listOfNotNull(origin, quality).joinToString(" · ").ifBlank { null }
    }

    private fun detailedLabel(): String? {
        val rate = sampleRateHz?.let(::formatKhz)
        return when {
            dsd -> codec
            lossless -> {
                val resolution = when {
                    bitDepth != null && rate != null -> "$bitDepth/${rate}kHz"
                    rate != null -> "${rate}kHz"
                    else -> null
                }
                listOfNotNull(codec, resolution).joinToString(" ").ifBlank { null }
            }
            else -> listOfNotNull(codec, bitrateKbps?.let { "$it kbps" }).joinToString(" ").ifBlank { null }
        }
    }

    companion object {
        fun resolve(
            song: Song,
            codec: String?,
            sampleRateHz: Int?,
            bitsPerSample: Int?,
            bitrate: Int?,
            dsdRateHz: Int?,
            showOrigin: Boolean = false,
        ): AudioQuality {
            val resolvedCodec = codec ?: codecFromMime(song.mimeType)
            val dsd = dsdRateHz != null || resolvedCodec?.startsWith("DSD") == true
            val lossless = dsd || resolvedCodec in LosslessCodecs || isLosslessMime(song.mimeType)
            return AudioQuality(
                codec = if (dsd) codec?.substringBefore(" (") ?: "DSD" else resolvedCodec,
                lossless = lossless,
                dsd = dsd,
                bitDepth = bitsPerSample?.takeIf { it > 1 && lossless },
                sampleRateHz = sampleRateHz ?: song.sampleRate?.takeIf { it > 0 },
                bitrateKbps = ((bitrate ?: song.bitrate)?.takeIf { it > 0 })?.let { if (it > 10_000) it / 1000 else it },
                origin = song.streamOriginName.takeIf { showOrigin },
            )
        }

        private val LosslessCodecs = setOf("FLAC", "ALAC", "PCM", "WAV", "AIFF", "APE", "WavPack", "Dolby TrueHD")

        private fun codecFromMime(mime: String?): String? {
            val subtype = mime?.substringAfter('/')?.lowercase() ?: return null
            return when {
                "flac" in subtype -> "FLAC"
                "alac" in subtype -> "ALAC"
                "wav" in subtype -> "WAV"
                "aiff" in subtype -> "AIFF"
                "dsf" in subtype || "dff" in subtype || "dsd" in subtype -> "DSD"
                "ape" in subtype -> "APE"
                "wavpack" in subtype -> "WavPack"
                "mpeg" in subtype || "mp3" in subtype -> "MP3"
                "mp4" in subtype || "aac" in subtype || "m4a" in subtype -> "AAC"
                "opus" in subtype -> "Opus"
                "ogg" in subtype || "vorbis" in subtype -> "Vorbis"
                else -> subtype.uppercase()
            }
        }

        private fun isLosslessMime(mime: String?): Boolean {
            val subtype = mime?.substringAfter('/')?.lowercase() ?: return false
            return listOf("flac", "alac", "wav", "aiff", "dsf", "dff", "ape", "wavpack").any { it in subtype }
        }

        private fun formatKhz(rateHz: Int): String {
            val khz = rateHz / 1000f
            return if (khz % 1f == 0f) khz.toInt().toString() else String.format(Locale.ROOT, "%.1f", khz)
        }
    }
}
