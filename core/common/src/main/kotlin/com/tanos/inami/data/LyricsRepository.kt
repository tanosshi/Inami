package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsSample
import com.tanos.inami.model.LyricsSourceReport
import com.tanos.inami.model.TranslatedLyrics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface LyricsRepository {
    fun observeLyrics(songId: Long): Flow<Lyrics>

    /** Which sources were asked for the song and what each said, live while a search runs; null before the first [load]. */
    fun observeSourceReport(songId: Long): Flow<LyricsSourceReport?>

    suspend fun load(songId: Long, title: String, artist: String, album: String): InamiResult<Lyrics>

    /** Cached translation for the song (null until [translate] has succeeded for the target language). */
    fun observeTranslation(songId: Long): Flow<TranslatedLyrics?>

    /** Name of the online source the song's lyrics came from, for the credit under them; null for local lyrics. */
    fun observeLyricsProvider(songId: Long): Flow<String?> = flowOf(null)

    /** A random library song whose stored synced lyrics have at least [minLines] sung lines, or null if there is none. */
    suspend fun randomSyncedSample(minLines: Int): LyricsSample? = null

    /** The effective translation target language (explicit preference or the device language). */
    fun observeTargetLanguage(): Flow<String>

    /** Translates the song's cached lyrics using the user's provider priority; caches the result. */
    suspend fun translate(songId: Long, title: String, artist: String): InamiResult<TranslatedLyrics>
}
