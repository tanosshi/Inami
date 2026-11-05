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
    val translated: Lyrics? = null,
    val showTranslated: Boolean = false,
    val isTranslating: Boolean = false,
    val translateIconVisible: Boolean = false,
    val canAutoTranslate: Boolean = false,
    val translationError: String? = null,
    val lyricsProvider: String? = null,
    val translationProvider: String? = null,
) {
    val canLoad: Boolean get() = songId != null && !isLoading

    /** What the lyrics view should render right now. */
    val displayedLyrics: Lyrics get() = if (showTranslated && translated != null) translated else lyrics

    val credit: String?
        get() {
            if (displayedLyrics !is Lyrics.Synced && displayedLyrics !is Lyrics.Plain) return null
            return translationProvider?.takeIf { showTranslated && translated != null }?.let { "Translation by $it" }
        }
}
