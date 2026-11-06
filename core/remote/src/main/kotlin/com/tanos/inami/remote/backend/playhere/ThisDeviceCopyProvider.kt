package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.remote.diagnostics.RemoteLog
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
        // The synced row decides; a song the cache hasn't caught up on yet is matched by the queued item's own
        // details. A row that shares nothing (lookup details off) is never matched by guesswork.
        val synced = context.cache.row(context.deviceId, RemoteEntityType.SONG, hostSongId) != null
        val wanted = (if (synced) wanted(context, hostSongId) else spec.asWanted()) ?: return null
        val candidates = candidates(wanted)
        val best = candidates
            .map { it to SongMatcher.score(wanted, it.asTrack()) }
            .maxByOrNull { it.second }
            ?.takeIf { it.second >= SongMatcher.SAME_SONG }
            ?.first
        if (best == null) {
            RemoteLog.source("THIS_DEVICE_COPY", if (candidates.isEmpty()) "no-candidates" else "no-match")
            return null
        }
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

    /**
     * This phone's songs that could be [wanted]: searched by the plain title, the title without version tags
     * and its normalised form, then title with artist, since the library search matches words as stored.
     */
    private suspend fun candidates(wanted: SongMatcher.Track): List<Song> {
        val plain = SongMatcher.stripVersionTags(wanted.title).trim()
        val queries = listOfNotNull(
            wanted.title.trim(),
            plain,
            SongMatcher.normalize(plain),
            wanted.artists.firstOrNull()?.let { "$plain $it" },
        ).filter(String::isNotBlank).distinct()
        val found = LinkedHashMap<Long, Song>()
        for (query in queries) {
            val songs = try {
                local.search(query).first()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            songs.asSequence()
                .filter { it.source == SongSource.LOCAL && it.sourceUri.isNotBlank() }
                .forEach { found.putIfAbsent(it.id, it) }
            if (found.size >= MAX_CANDIDATES) break
        }
        return found.values.take(MAX_CANDIDATES)
    }

    private fun MediaItemSpec.asWanted(): SongMatcher.Track? =
        title.takeIf(String::isNotBlank)?.let {
            SongMatcher.Track(it, listOf(artist).filter(String::isNotBlank), album.takeIf(String::isNotBlank), durationMs.takeIf { d -> d > 0 })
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
