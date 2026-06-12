package com.tanos.inami.data.internal

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import org.jaudiotagger.audio.AudioFileIO
import java.io.File
import javax.inject.Inject

internal class ReplayGainReader @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    data class Gains(val trackGainDb: Double?, val albumGainDb: Double?) {
        val isEmpty: Boolean get() = trackGainDb == null && albumGainDb == null

        companion object {
            val EMPTY = Gains(null, null)
        }
    }

    /** Read gains for [sourceUri] (a MediaStore `content://` URI or a SAF/`file://` document). */
    fun read(sourceUri: String): Gains {
        val file = resolveFile(sourceUri) ?: return Gains.EMPTY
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

    private fun resolveFile(sourceUri: String): File? {
        val uri = runCatching { Uri.parse(sourceUri) }.getOrNull() ?: return null
        when (uri.scheme) {
            "file" -> uri.path?.let { return File(it).takeIf(File::exists) }
            "content" -> {
                @Suppress("DEPRECATION")
                val projection = arrayOf(MediaStore.Audio.Media.DATA)
                runCatching {
                    context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            @Suppress("DEPRECATION")
                            val path = c.getString(c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA))
                            if (!path.isNullOrBlank()) return File(path).takeIf(File::exists)
                        }
                    }
                }
            }
        }
        return null
    }
}
