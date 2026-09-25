package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.data.RemotePlaybackUnavailableException
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.remote.backend.RemoteBackendContext
import kotlinx.coroutines.CancellationException

/** This device's own online search (D6): its connection and its provider settings, never the other device's. */
fun interface OnlineTrackSearch {
    suspend fun candidates(query: String, limit: Int): List<RemoteTrack>
}

/**
 * Plays an online match of another device's song (D6). Matches of [minimumConfidence] or better play
 * automatically; weaker ones are refused with their candidates, so the user can choose or stream from
 * the device instead. Without the song's details from the other device it does not guess.
 */
class OnlineProvider(
    private val context: RemoteBackendContext,
    private val search: OnlineTrackSearch,
    private val resolve: suspend (RemoteTrack) -> MediaItemSpec,
    private val deviceName: () -> String,
    private val minimumConfidence: () -> Double = { SongMatcher.SAME_SONG },
) : PlaybackSourceProvider, OnlineCandidateSource {
    override suspend fun open(spec: MediaItemSpec, hostSongId: String): MediaItemSpec? {
        val wanted = ThisDeviceCopyProvider.wanted(context, hostSongId) ?: throw RemotePlaybackUnavailableException(
            "Online playback unavailable · ${deviceName()} isn't sharing song details for online matching")
        val query = listOfNotNull(wanted.artists.firstOrNull(), SongMatcher.stripVersionTags(wanted.title)).joinToString(" ")
        val tracks = try {
            search.candidates(query, MAX_CANDIDATES)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw RemotePlaybackUnavailableException("Online search isn't available right now")
        }
        val ranked = tracks
            .map { it to SongMatcher.score(wanted, SongMatcher.Track(it.title, listOfNotNull(it.artist), it.album, it.durationMs.takeIf { d -> d > 0 })) }
            .sortedByDescending { it.second }
        val best = ranked.firstOrNull() ?: throw RemotePlaybackUnavailableException("No online match was found for this song")
        if (best.second < minimumConfidence()) throw LowConfidenceMatchException(ranked.take(3))
        return openCandidate(spec, best.first)
    }

    override suspend fun openCandidate(spec: MediaItemSpec, track: RemoteTrack): MediaItemSpec {
        val resolved = try {
            resolve(track)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw RemotePlaybackUnavailableException("The online match couldn't be opened")
        }
        return resolved.copy(id = spec.id, title = spec.title, artist = spec.artist, album = spec.album,
            artworkUri = spec.artworkUri ?: resolved.artworkUri)
    }

    companion object {
        private const val MAX_CANDIDATES = 10
    }
}
