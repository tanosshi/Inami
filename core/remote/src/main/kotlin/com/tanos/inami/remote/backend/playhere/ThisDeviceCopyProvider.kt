package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.data.MusicRepository
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.RemoteDomainMapper
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteSongDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Plays this device's own copy of another device's song when it has one (D4). The match needs what the
 * other device shares about the song (its lookup identity or metadata); without it nothing is guessed.
 * The local file plays through its normal URI and nothing is written to the Remote cache.
 */
class ThisDeviceCopyProvider(
    private val context: RemoteBackendContext,
    private val local: MusicRepository,
) : PlaybackSourceProvider {
    override suspend fun open(spec: MediaItemSpec, hostSongId: String): MediaItemSpec? {
        val wanted = wanted(context, hostSongId) ?: return null
        val candidates = try {
            local.search(SongMatcher.normalize(SongMatcher.stripVersionTags(wanted.title))).first().take(MAX_CANDIDATES)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
        val best = candidates
            .filter { it.source == SongSource.LOCAL && it.sourceUri.isNotBlank() }
            .map { it to SongMatcher.score(wanted, it.asTrack()) }
            .maxByOrNull { it.second }
            ?.takeIf { it.second >= SongMatcher.SAME_SONG }
            ?.first ?: return null
        return spec.copy(
            uri = best.sourceUri,
            mimeType = best.mimeType,
            sourceUrl = null,
            sourceBackend = null,
            httpHeaders = emptyMap(),
            streamExpiresAtMillis = null,
            trackGainDb = best.trackGainDb,
            albumGainDb = best.albumGainDb,
        )
    }

    private fun Song.asTrack() = SongMatcher.Track(title, listOf(artist), album, durationMs.takeIf { it > 0 })

    companion object {
        private const val MAX_CANDIDATES = 25

        /**
         * What the other device says about a song, for matching: its lookup identity first, then shared
         * title and artists. Null when it shares neither.
         */
        suspend fun wanted(context: RemoteBackendContext, hostSongId: String): SongMatcher.Track? {
            val row = context.cache.row(context.deviceId, RemoteEntityType.SONG, hostSongId) ?: return null
            val dto = RemoteDomainMapper.decode(RemoteSongDto.serializer(), row.payload) ?: return null
            dto.lookupIdentity?.let { identity ->
                return SongMatcher.Track(identity.lookupTitle, identity.lookupArtists, identity.lookupAlbum,
                    identity.durationMs ?: dto.durationMs.takeIf { it > 0 })
            }
            val title = dto.title?.takeIf(String::isNotBlank) ?: return null
            return SongMatcher.Track(title, dto.artists.mapNotNull { it.name }, dto.album?.title, dto.durationMs.takeIf { it > 0 })
        }
    }
}
