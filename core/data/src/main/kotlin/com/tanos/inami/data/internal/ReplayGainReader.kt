package com.tanos.inami.data.internal

import org.jaudiotagger.audio.AudioFileIO
import javax.inject.Inject

internal class ReplayGainReader @Inject constructor(
    private val fileResolver: AudioSourceFileResolver,
) {

    data class Gains(val trackGainDb: Double?, val albumGainDb: Double?) {
        val isEmpty: Boolean get() = trackGainDb == null && albumGainDb == null

        companion object {
            val EMPTY = Gains(null, null)
        }
    }

    /** Read gains for [sourceUri] (a MediaStore `content://` URI or a SAF/`file://` document). */
    fun read(sourceUri: String): Gains {
        val file = fileResolver.resolveFile(sourceUri) ?: return Gains.EMPTY
        return runCatching {
            val tag = AudioFileIO.read(file).tag ?: return Gains.EMPTY
            Gains(
                trackGainDb = tag.parseGain("REPLAYGAIN_TRACK_GAIN"),
                albumGainDb = tag.parseGain("REPLAYGAIN_ALBUM_GAIN"),
            )
        }.getOrDefault(Gains.EMPTY)
    }

    private fun org.jaudiotagger.tag.Tag.parseGain(fieldId: String): Double? {
        val raw = runCatching { getFirst(fieldId) }.getOrNull()?.trim()
        if (raw.isNullOrEmpty()) return null
        val numeric = raw.substringBefore("dB").substringBefore("db").trim()
        return numeric.toDoubleOrNull()
    }
}
