package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.ProfileUiState
import kotlinx.coroutines.flow.StateFlow

enum class RemoteSearchScope {
    ALL,
    YOUTUBE,
    SOUNDCLOUD,
    SOULSEEK,
}

data class StreamingEngineState(
    val available: Boolean = false,
    val version: String? = null,
    val updating: Boolean = false,
    val status: String = "yt-dlp is not installed",
)

data class SoulseekConnectionState(
    val username: String? = null,
    val connecting: Boolean = false,
    val status: String? = null,
)

data class RemoteSearchState(
    val query: String = "",
    val scope: RemoteSearchScope = RemoteSearchScope.ALL,
    val results: List<RemoteTrack> = emptyList(),
    val artists: List<RemoteArtist> = emptyList(),
    val searching: Boolean = false,
    val message: String? = null,
)

data class DesktopDownloadItem(
    val id: String,
    val track: RemoteTrack,
    val format: DownloadFormat,
    val state: DownloadState,
)

interface StreamingService : AutoCloseable {
    val searchState: StateFlow<RemoteSearchState>
    val engineState: StateFlow<StreamingEngineState>
    val soulseekState: StateFlow<SoulseekConnectionState>
    val downloads: StateFlow<List<DesktopDownloadItem>>

    fun search(query: String, scope: RemoteSearchScope, settings: AppSettings)
    fun cancelSearch()
    suspend fun findMissingAlbumSongs(artist: String, album: String, localTitles: Set<String>): Result<List<CatalogTrack>>
    suspend fun resolve(track: RemoteTrack, settings: AppSettings): Result<MediaItemSpec>
    fun updateEngine()
    fun loginSoulseek(username: String, password: String)
    fun logoutSoulseek()
    fun download(track: RemoteTrack, format: DownloadFormat, settings: AppSettings)
    fun pauseDownload(id: String)
    fun resumeDownload(id: String, settings: AppSettings)
    fun cancelDownload(id: String)
    fun retryDownload(id: String, settings: AppSettings)
    fun removeDownload(id: String)
}

fun rankRemoteRecommendations(
    candidates: List<RemoteTrack>,
    profile: ProfileUiState,
    improvementEnabled: Boolean,
): List<RemoteTrack> {
    if (!improvementEnabled || profile.topArtists.isEmpty()) return candidates
    val weights = profile.topArtists.associate { it.name.lowercase() to it.playCount }
    return candidates.sortedByDescending { candidate ->
        recommendationProfileScore(candidate, weights)
    }
}

fun recommendationProfileScore(candidate: RemoteTrack, artistWeights: Map<String, Long>): Long {
    val candidateArtist = candidate.artist.orEmpty().lowercase()
    if (candidateArtist.isBlank()) return 0L
    return artistWeights.entries.maxOfOrNull { (artist, count) ->
        if (candidateArtist.contains(artist) || artist.contains(candidateArtist)) count else 0L
    } ?: 0L
}
