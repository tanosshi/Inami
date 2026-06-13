package com.tanos.inami.feature.lyrics

import androidx.compose.runtime.Immutable
import com.tanos.inami.model.Lyrics

@Immutable
data class LyricsUiState(
    val lyrics: Lyrics = Lyrics.None,
    val songId: Long? = null,
    val title: String = "",
    val artist: String = "",
    val artworkUri: String? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
) {
    val canLoad: Boolean get() = songId != null && !isLoading
}
