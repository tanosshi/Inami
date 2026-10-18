package com.tanos.inami.feature.streaming.search

import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.YouTubeMusicPlaylist

data class SearchUiState(
    val query: String = "",
    val phase: SearchPhase = SearchPhase.Idle,
    val localResults: List<Song> = emptyList(),
    val favoriteSongIds: Set<Long> = emptySet(),
    val resolvingIds: Set<String> = emptySet(),
    val disclaimerAccepted: Boolean = true,
    val hasEnabledOnlineSearch: Boolean = false,
    val soulseekFilterEnabled: Boolean = false,
    val soundCloudFilterEnabled: Boolean = false,
    val youtubeMusicFilterEnabled: Boolean = false,
    val message: String? = null,
    val activityStatus: String? = null,
    val lyricsQuery: String? = null,
    val matchedLyrics: Map<Long, List<String>> = emptyMap(),
    val isLyricsSearchLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val idle: SearchIdleContent = SearchIdleContent(),
    val soulseekSignIn: SoulseekSignInState = SoulseekSignInState(),
)

/** Signed in until the account is known to be missing, so the sign-in card never flashes for a signed-in user. */
data class SoulseekSignInState(
    val signedIn: Boolean = true,
    val isSigningIn: Boolean = false,
    val error: String? = null,
)

data class SearchIdleContent(
    val recentSearches: List<String> = emptyList(),
    val artists: List<IdleArtist> = emptyList(),
    val artistsFromHistory: Boolean = false,
)

data class IdleArtist(
    val id: Long,
    val name: String,
    val imageUri: String?,
    val playCount: Int,
    val trackCount: Int,
) {
    fun toRemoteArtist() = RemoteArtist(sourceId = id.toString(), name = name, imageUrl = imageUri)
}

sealed interface SearchPhase {
    data object Idle : SearchPhase

    data object Loading : SearchPhase

    data object Empty : SearchPhase

    data class Results(
        val tracks: List<RemoteTrack>,
        val artists: List<RemoteArtist> = emptyList(),
        val playlists: List<YouTubeMusicPlaylist> = emptyList(),
        val isIncremental: Boolean = false,
    ) : SearchPhase

    data class Error(val reason: String) : SearchPhase
}
