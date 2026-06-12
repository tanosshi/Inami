package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.Lyrics
import kotlinx.coroutines.flow.Flow

interface LyricsRepository {
    fun observeLyrics(songId: Long): Flow<Lyrics>

    suspend fun load(songId: Long, title: String, artist: String, album: String): InamiResult<Lyrics>
}
