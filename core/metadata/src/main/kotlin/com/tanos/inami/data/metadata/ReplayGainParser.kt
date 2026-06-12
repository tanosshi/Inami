package com.tanos.inami.data.metadata

import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.Tag
import java.io.File

data class ReplayGain(
    val trackGainDb: Double? = null,
    val albumGainDb: Double? = null,
) {
    val isEmpty: Boolean get() = trackGainDb == null && albumGainDb == null

    companion object {
        val EMPTY = ReplayGain()
    }
}

object ReplayGainParser {

    private val TRACK_KEYS = listOf(
        "REPLAYGAIN_TRACK_GAIN",
        "replaygain_track_gain",
        "REPLAYGAIN TRACK GAIN",
    )
    private val ALBUM_KEYS = listOf(
        "REPLAYGAIN_ALBUM_GAIN",
        "replaygain_album_gain",
        "REPLAYGAIN ALBUM GAIN",
    )

    fun parse(file: File): ReplayGain {
        if (!file.exists()) return ReplayGain.EMPTY
        return runCatching {
            val tag = AudioFileIO.read(file).tag ?: return ReplayGain.EMPTY
            ReplayGain(
                trackGainDb = readGain(tag, TRACK_KEYS),
                albumGainDb = readGain(tag, ALBUM_KEYS),
            )
        }.getOrDefault(ReplayGain.EMPTY)
    }

    private fun readGain(tag: Tag, keys: List<String>): Double? {
        for (key in keys) {
            val raw = runCatching { tag.getFirst(key) }.getOrNull()
            val parsed = parseGainDb(raw)
            if (parsed != null) return parsed
        }
        return null
    }

    fun parseGainDb(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
            .removeSuffix("dB").removeSuffix("DB").removeSuffix("db").removeSuffix("Db")
            .trim()
        return cleaned.toDoubleOrNull()
    }
}
