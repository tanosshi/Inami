package com.tanos.inami.data

import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The lyrics file that belongs next to a song file, in [folder]. [access] is what Android wants to be asked before
 * Inami may write there; null when it already may.
 */
data class LyricsSidecar(val fileName: String, val folder: String, val exists: Boolean, val access: FileWriteAccess? = null)

/** [fileWritten] is null when no file was asked for. */
data class LyricsSaveResult(val fileWritten: Boolean?)

/** [fileRestored] is null when no file had been replaced. */
data class LyricsRestoreResult(val lyrics: String?, val fileRestored: Boolean?)

/** Lyrics a person changed themselves. Searches, song files and song info never replace them. */
interface LyricsEditRepository {
    fun observeEdited(songId: Long): Flow<Boolean>

    /** The stored text with its time stamps, looked up first if the song has none yet; null when nothing is found. */
    suspend fun load(song: Song): String?

    /** Null when the song has no file on this phone that could have a neighbour. */
    suspend fun sidecar(song: Song): LyricsSidecar?

    suspend fun save(song: Song, lyrics: String, besideSong: Boolean): LyricsSaveResult

    /** Drops the changed version, puts a lyrics file it replaced back, and returns what the song has now. */
    suspend fun restoreOriginal(song: Song): LyricsRestoreResult
}

object NoLyricsEdits : LyricsEditRepository {
    override fun observeEdited(songId: Long): Flow<Boolean> = flowOf(false)
    override suspend fun load(song: Song): String? = null
    override suspend fun sidecar(song: Song): LyricsSidecar? = null
    override suspend fun save(song: Song, lyrics: String, besideSong: Boolean) = LyricsSaveResult(fileWritten = null)
    override suspend fun restoreOriginal(song: Song) = LyricsRestoreResult(lyrics = null, fileRestored = null)
}
