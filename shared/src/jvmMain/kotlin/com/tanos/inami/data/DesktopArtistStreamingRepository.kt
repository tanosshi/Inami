package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

class DesktopArtistStreamingRepository(
    private val service: DesktopStreamingService,
    private val settings: SettingsRepository,
) : StreamingRepository {
    override fun search(query: String, limit: Int) = flow<InamiResult<List<RemoteTrack>>> {
        emit(InamiResult.Loading)
        emit(result { service.artistTracks(query, limit, settings.observeSettings().first()) })
    }
    override fun searchArtists(query: String, limit: Int) = flow<InamiResult<List<RemoteArtist>>> {
        emit(InamiResult.Loading)
        emit(result {
            val options = settings.observeSettings().first()
            if (options.networking.offlineMode || !options.deezerArtistSearchEnabled) emptyList()
            else service.artistProfiles(query, limit)
        })
    }
    override suspend fun canonicalizeArtistName(name: String): String? = null
    override suspend fun cleanTrackMetadata(track: RemoteTrack) = track
    override suspend fun albumTracks(artist: String, album: String) =
        service.findMissingAlbumSongs(artist, album, emptySet()).getOrThrow()
    override suspend fun resolveToSpec(track: RemoteTrack, forceRefresh: Boolean) =
        result { service.resolve(track, settings.observeSettings().first()).getOrThrow() }
    override suspend fun prefetchToSpec(track: RemoteTrack) = resolveToSpec(track, false)
    override suspend fun resolve(track: RemoteTrack): InamiResult<StreamResult> = result {
        val spec = service.resolve(track, settings.observeSettings().first()).getOrThrow()
        StreamResult(url = spec.uri, mimeType = spec.mimeType, deliveryMethod = spec.deliveryMethod,
            httpHeaders = spec.httpHeaders, expiresAtMillis = spec.streamExpiresAtMillis, backend = track.backend,
            artist = spec.artist, title = spec.title, durationMs = spec.durationMs, thumbnailUrl = spec.artworkUri)
    }

    private suspend fun <T> result(action: suspend () -> T): InamiResult<T> = try {
        InamiResult.Success(action())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        InamiResult.Error(error)
    }
}
