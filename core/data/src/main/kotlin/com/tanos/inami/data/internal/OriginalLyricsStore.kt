package com.tanos.inami.data.internal

import android.content.Context
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a song's lyrics were before the first change, so going back works without a connection. */
@Serializable
internal data class OriginalLyrics(
    val lyrics: String? = null,
    val origin: String? = null,
    val provider: String? = null,
    /** Set once the changed lyrics were also written next to the song. */
    val fileReplaced: Boolean = false,
    /** What that file held before; null when there was none. Earlier versions kept only this text. */
    val fileBefore: String? = null,
    /** The same, byte for byte, as Base64. */
    val fileBytes: String? = null,
    /** The lyrics are back, but the file next to the song still holds the changed ones. */
    val fileWaits: Boolean = false,
) {
    fun fileContent(): ByteArray? = fileBytes?.let { Base64.getDecoder().decode(it) } ?: fileBefore?.toByteArray()
}

@Singleton
internal class OriginalLyricsStore @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    fun read(songId: Long): OriginalLyrics? =
        runCatching { json.decodeFromString<OriginalLyrics>(String(AtomicFile(file(songId)).readFully())) }.getOrNull()

    fun write(songId: Long, original: OriginalLyrics) {
        val target = AtomicFile(file(songId).apply { parentFile?.mkdirs() })
        val out = target.startWrite()
        try {
            out.write(json.encodeToString(OriginalLyrics.serializer(), original).toByteArray())
            target.finishWrite(out)
        } catch (error: IOException) {
            target.failWrite(out)
            throw error
        }
    }

    fun delete(songId: Long) {
        AtomicFile(file(songId)).delete()
    }

    private fun file(songId: Long) = File(File(context.filesDir, FOLDER), "$songId.json")

    private companion object {
        const val FOLDER = "original_lyrics"
    }
}
