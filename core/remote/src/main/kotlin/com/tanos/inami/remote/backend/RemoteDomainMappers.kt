package com.tanos.inami.remote.backend

import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsAttribution
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SongListItem
import com.tanos.inami.remote.cache.RemoteCachedRow
import com.tanos.inami.remote.cache.RemoteSongCacheEntity
import com.tanos.inami.remote.protocol.RemoteAlbumDto
import com.tanos.inami.remote.protocol.RemoteArtistDto
import com.tanos.inami.remote.protocol.RemoteGenreDto
import com.tanos.inami.remote.protocol.RemoteLyricsDto
import com.tanos.inami.remote.protocol.RemoteLyricsKind
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemoteProtocol
import com.tanos.inami.remote.protocol.RemoteSongDto
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException

/**
 * Cache rows -> existing domain models (FOCUS §24-25). Domain IDs are cache IDs; host IDs, revisions
 * and other wire fields stay inside the Remote layer. Redacted fields fall back to neutral labels.
 */
internal class RemoteDomainMapper(private val deviceId: String) {
    fun songDto(row: RemoteSongCacheEntity): RemoteSongDto? = decode(RemoteSongDto.serializer(), row.payload)

    fun song(row: RemoteSongCacheEntity): Song? = songDto(row)?.let { songFromDto(row.cacheId, it) }

    fun songFromDto(cacheId: Long, dto: RemoteSongDto): Song = Song(
        id = cacheId,
        title = title(dto),
        artist = artistLine(dto),
        album = album(dto),
        durationMs = dto.durationMs,
        trackNumber = dto.trackNumber ?: 0,
        year = dto.year ?: 0,
        genres = dto.genres.mapNotNull { it.name },
        artworkUri = dto.artwork?.let { RemoteUris.artwork(deviceId, it) },
        sourceUri = RemoteUris.song(deviceId, dto.id),
        source = SongSource.REMOTE,
        discNumber = dto.discNumber ?: 0,
        dateAddedSec = (dto.dateAddedMs ?: 0L) / 1_000,
    )

    fun songListItem(row: RemoteSongCacheEntity): SongListItem? = songDto(row)?.let { dto ->
        SongListItem(
            id = row.cacheId,
            title = title(dto),
            artist = artistLine(dto),
            album = album(dto),
            durationMs = dto.durationMs,
            artworkUri = dto.artwork?.let { RemoteUris.artwork(deviceId, it) },
            year = dto.year ?: 0,
            trackNumber = dto.trackNumber ?: 0,
            dateAddedSec = (dto.dateAddedMs ?: 0L) / 1_000,
            playCount = (dto.playCount ?: 0L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            lastPlayedSec = dto.lastPlayedMs?.div(1_000),
        )
    }

    fun albumDto(row: RemoteCachedRow): RemoteAlbumDto? = decode(RemoteAlbumDto.serializer(), row.payload)

    fun album(cacheId: Long, dto: RemoteAlbumDto, artistIds: Map<String, Long>): Album = Album(
        id = cacheId,
        name = dto.title ?: UNKNOWN_ALBUM,
        artistId = dto.artists.firstOrNull()?.id?.let(artistIds::get),
        artistName = dto.albumArtist ?: dto.artists.mapNotNull { it.name }.joinToString(ARTIST_SEPARATOR),
        year = dto.year,
        artworkUri = dto.artwork?.let { RemoteUris.artwork(deviceId, it) },
        trackCount = dto.songCount,
    )

    fun artist(row: RemoteCachedRow): Artist? = decode(RemoteArtistDto.serializer(), row.payload)?.let { dto ->
        Artist(
            id = row.cacheId,
            name = dto.name ?: UNKNOWN_ARTIST,
            albumCount = dto.albumCount,
            trackCount = dto.songCount,
            imageUri = dto.artwork?.let { RemoteUris.artwork(deviceId, it) },
        )
    }

    fun genreDto(row: RemoteCachedRow): RemoteGenreDto? = decode(RemoteGenreDto.serializer(), row.payload)

    fun genre(row: RemoteCachedRow): Genre? = genreDto(row)?.let { dto ->
        Genre(id = row.cacheId, name = dto.name ?: UNKNOWN_GENRE, trackCount = dto.songCount)
    }

    fun playlistDto(row: RemoteCachedRow): RemotePlaylistDto? = decode(RemotePlaylistDto.serializer(), row.payload)

    fun playlist(row: RemoteCachedRow): Playlist? = playlistDto(row)?.let { dto ->
        Playlist(
            id = row.cacheId,
            name = dto.name ?: UNKNOWN_PLAYLIST,
            createdAtSec = (dto.createdAtMs ?: 0L) / 1_000,
            isSmart = dto.smart,
            trackCount = dto.songCount,
            artworkUris = listOfNotNull(dto.artwork?.let { RemoteUris.artwork(deviceId, it) }),
        )
    }

    // Shared metadata first, then the lookup identity the host allows without it (FOCUS §47); never invented.
    private fun title(dto: RemoteSongDto): String = dto.title ?: dto.lookupIdentity?.lookupTitle ?: UNKNOWN_TITLE

    private fun album(dto: RemoteSongDto): String = dto.album?.title ?: dto.lookupIdentity?.lookupAlbum.orEmpty()

    private fun artistLine(dto: RemoteSongDto): String =
        dto.artists.mapNotNull { it.name }.joinToString(ARTIST_SEPARATOR)
            .ifEmpty { dto.albumArtist ?: dto.lookupIdentity?.lookupArtists?.joinToString(ARTIST_SEPARATOR)?.ifEmpty { null } ?: UNKNOWN_ARTIST }

    companion object {
        const val UNKNOWN_TITLE = "Unknown title"
        const val UNKNOWN_ARTIST = "Unknown artist"
        const val UNKNOWN_ALBUM = "Unknown album"
        const val UNKNOWN_GENRE = "Unknown genre"
        const val UNKNOWN_PLAYLIST = "Untitled playlist"
        private const val ARTIST_SEPARATOR = ", "

        fun lyricsDto(payload: String): RemoteLyricsDto? = decode(RemoteLyricsDto.serializer(), payload)

        fun lyrics(dto: RemoteLyricsDto): Lyrics = when (dto.kind) {
            RemoteLyricsKind.SYNCED -> {
                val lines = dto.lines.map { LyricLine(startMs = (it.timestampMs ?: 0L).coerceAtLeast(0L), text = it.text) }
                if (lines.isEmpty()) Lyrics.None else Lyrics.Synced(lines.sortedBy { it.startMs }, LyricsAttribution.of(dto.attribution))
            }
            RemoteLyricsKind.PLAIN -> {
                val text = dto.text ?: dto.lines.joinToString("\n") { it.text }
                if (text.isBlank()) Lyrics.None else Lyrics.Plain(text, LyricsAttribution.of(dto.attribution))
            }
            RemoteLyricsKind.NONE -> Lyrics.None
        }

        /** Cache rows were written by this app; a row that no longer decodes is skipped, never fatal. */
        fun <T> decode(serializer: KSerializer<T>, payload: String): T? = try {
            RemoteProtocol.json.decodeFromString(serializer, payload)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
