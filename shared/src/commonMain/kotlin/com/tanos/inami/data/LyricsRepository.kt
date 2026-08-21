package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsSourceReport
import com.tanos.inami.model.TranslatedLyrics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface LyricsRepository {
    fun observeLyrics(songId: Long): Flow<Lyrics>

    /** The provider attempts + accuracy for the most recently loaded song. */
    val lastSourceReport: StateFlow<LyricsSourceReport?>

    suspend fun load(songId: Long, title: String, artist: String, album: String): InamiResult<Lyrics>

    /** Cached translation for the song (null until [translate] has succeeded for the target language). */
    fun observeTranslation(songId: Long): Flow<TranslatedLyrics?>

    /** The effective translation target language (explicit preference or the device language). */
    fun observeTargetLanguage(): Flow<String>

    /** Translates the song's cached lyrics using the user's provider priority; caches the result. */
    suspend fun translate(songId: Long, title: String, artist: String): InamiResult<TranslatedLyrics>
}
