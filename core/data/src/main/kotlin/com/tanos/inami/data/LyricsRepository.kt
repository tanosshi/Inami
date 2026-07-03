package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsSourceReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface LyricsRepository {
    fun observeLyrics(songId: Long): Flow<Lyrics>

    /** The provider attempts + accuracy for the most recently loaded song. */
    val lastSourceReport: StateFlow<LyricsSourceReport?>

    suspend fun load(songId: Long, title: String, artist: String, album: String): InamiResult<Lyrics>
}
