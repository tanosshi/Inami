package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.data.SpotifyTrackMatcher
import com.tanos.inami.database.SpotifySongMatchDao
import com.tanos.inami.database.SpotifySongMatchEntity
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SpotifyImportTrack
import com.tanos.inami.model.spotifyUri
import kotlinx.coroutines.CoroutineScope

/** Finds the YouTube recording a Spotify song plays from and remembers it, so a song is only searched once. */
internal class SpotifySongs(
    private val matches: SpotifySongMatchDao,
    scope: CoroutineScope,
    searchSongs: suspend (String, Int) -> Result<List<RemoteTrack>>,
    searchVideos: suspend (String, Int) -> Result<List<RemoteTrack>>,
    private val nowSec: () -> Long = { System.currentTimeMillis() / 1_000L },
) {
    private val matcher = SpotifyTrackMatcher(searchSongs, searchVideos)
    private val searches = SharedCalls<String, Result<RemoteTrack?>>(scope)

    /** The YouTube track under the song's Spotify names and cover, or null when YouTube Music has none. */
    suspend fun recordingOf(track: RemoteTrack): Result<RemoteTrack?> {
        val uri = track.spotifyUri ?: return Result.success(track)
        val known = matches.get(uri)
        val sourceId = known?.sourceId
        val sourceUrl = known?.sourceUrl
        if (sourceId != null && sourceUrl != null) return Result.success(track.playedFrom(sourceId, sourceUrl))
        if (known != null && nowSec() - known.checkedAtSec < SEARCH_AGAIN_AFTER_SEC) return Result.success(null)
        val found = searches.join(uri) {
            matcher.match(SpotifyImportTrack(uri, track.title, track.artist.orEmpty(), track.durationMs)).onSuccess {
                matches.upsert(SpotifySongMatchEntity(uri, it?.sourceId, it?.sourceUrl, nowSec()))
            }
        }
        return found.map { it?.let { match -> track.playedFrom(match.sourceId, match.sourceUrl) } }
    }

    private fun RemoteTrack.playedFrom(id: String, url: String) = copy(sourceId = id, sourceUrl = url, namedByCatalog = true)

    private companion object {
        const val SEARCH_AGAIN_AFTER_SEC = 24 * 60 * 60L
    }
}
