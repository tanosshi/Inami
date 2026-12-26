package com.tanos.inami.data.internal

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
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
    /** What that file held before; null when there was none. */
    val fileBefore: String? = null,
)

@Singleton
internal class OriginalLyricsStore @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    fun read(songId: Long): OriginalLyrics? =
        runCatching { json.decodeFromString<OriginalLyrics>(file(songId).readText()) }.getOrNull()

    fun write(songId: Long, original: OriginalLyrics) {
        file(songId).apply { parentFile?.mkdirs() }.writeText(json.encodeToString(OriginalLyrics.serializer(), original))
    }

    fun delete(songId: Long) {
        file(songId).delete()
    }

    private fun file(songId: Long) = File(File(context.filesDir, FOLDER), "$songId.json")

    private companion object {
        const val FOLDER = "original_lyrics"
    }
}
