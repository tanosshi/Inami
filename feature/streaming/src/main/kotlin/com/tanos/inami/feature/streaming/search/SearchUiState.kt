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
    /** Soulseek is what this person said they want Inami for, so search opens on it. */
    val soulseekFirst: Boolean = false,
    val soundCloudFilterEnabled: Boolean = false,
    val youtubeMusicFilterEnabled: Boolean = false,
    /** What the user chose to leave out of online results ("AI music and explicit songs"); null for nothing. */
    val hiddenMusic: String? = null,
    val message: String? = null,
    val activityStatus: String? = null,
    val lyricsQuery: String? = null,
    val matchedLyrics: Map<Long, List<String>> = emptyMap(),
    val lyricsSearchStatus: LyricsSearchStatus = LyricsSearchStatus.Idle,
    val isRefreshing: Boolean = false,
    val idle: SearchIdleContent = SearchIdleContent(),
)

/** Search through the lyrics of the songs in the library, which runs beside the search for their titles. */
enum class LyricsSearchStatus { Idle, Searching, Failed }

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

    data class PlaylistLink(
        val link: SearchPlaylistLink,
        val loading: Boolean = false,
        val detailsFailed: Boolean = false,
    ) : SearchPhase

    data class Results(
        val tracks: List<RemoteTrack>,
        val artists: List<RemoteArtist> = emptyList(),
        val playlists: List<YouTubeMusicPlaylist> = emptyList(),
        val isIncremental: Boolean = false,
    ) : SearchPhase

    data class Error(val reason: String) : SearchPhase
}
