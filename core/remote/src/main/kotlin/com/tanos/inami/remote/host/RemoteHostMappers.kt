package com.tanos.inami.remote.host

import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.remote.protocol.RemoteAlbumDto
import com.tanos.inami.remote.protocol.RemoteAlbumRef
import com.tanos.inami.remote.protocol.RemoteArtistDto
import com.tanos.inami.remote.protocol.RemoteArtistRef
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.protocol.RemoteFolderDto
import com.tanos.inami.remote.protocol.RemoteGenreDto
import com.tanos.inami.remote.protocol.RemoteGenreRef
import com.tanos.inami.remote.protocol.RemoteLookupIdentity
import com.tanos.inami.remote.protocol.RemoteLyricLineDto
import com.tanos.inami.remote.protocol.RemoteLyricsDto
import com.tanos.inami.remote.protocol.RemoteLyricsKind
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemoteSongDto

/** Host-side facts a song row needs that the shared `Song` model does not carry. */
data class RemoteHostSongFacts(
    /** Artist references with host IDs; names are optional. Never derived by guessing IDs. */
    val artists: List<RemoteArtistRef>,
    val albumId: Long? = null,
    val albumArtist: String? = null,
    val genres: List<RemoteGenreRef> = emptyList(),
    val folderId: Long? = null,
    val playCount: Long? = null,
    val lastPlayedMs: Long? = null,
    val favourite: Boolean? = null,
    val available: Boolean = true,
    val artworkRevision: String? = null,
    val providerIds: Map<String, String> = emptyMap(),
    val revision: Long = 0,
)

/**
 * Explicit domain -> wire mapping for hosts (FOCUS §93). Only listed fields are copied: file paths,
 * content/SAF URIs, stream URLs, artwork URIs, gain, bitrate, size and import logs never reach a DTO.
 * The result is the full host view; apply [RemoteRedactor] per client before serializing.
 */
object RemoteHostMappers {
    fun song(song: Song, facts: RemoteHostSongFacts): RemoteSongDto {
        val id = song.id.toString()
        val title = song.title.nonBlank()
        val album = song.album.nonBlank()
        val lookupArtists = facts.artists.mapNotNull { it.name?.nonBlank() }
            .ifEmpty { listOfNotNull(song.artist.nonBlank()) }
        return RemoteSongDto(
            id = id,
            mediaId = id,
            title = title,
            artists = facts.artists,
            album = facts.albumId?.let { RemoteAlbumRef(it.toString(), album) },
            albumArtist = facts.albumArtist?.nonBlank(),
            year = song.year.takeIf { it > 0 },
            genres = facts.genres,
            folderId = facts.folderId?.toString(),
            trackNumber = song.trackNumber.takeIf { it > 0 },
            discNumber = song.discNumber.takeIf { it > 0 },
            durationMs = song.durationMs.coerceAtLeast(0L),
            dateAddedMs = song.dateAddedSec.takeIf { it > 0L }?.let { it * 1_000L },
            lastPlayedMs = facts.lastPlayedMs,
            playCount = facts.playCount,
            favourite = facts.favourite,
            available = facts.available,
            artwork = facts.artworkRevision?.nonBlank()?.let {
                RemoteArtworkRef(RemoteArtworkEntity.SONG.wireName, id, it)
            },
            lookupIdentity = title?.let {
                RemoteLookupIdentity(
                    remoteSongId = id,
                    lookupTitle = it,
                    lookupArtists = lookupArtists,
                    lookupAlbum = album,
                    durationMs = song.durationMs.takeIf { duration -> duration > 0L },
                    providerIds = facts.providerIds,
                )
            },
            revision = facts.revision,
        )
    }

    fun album(
        album: Album,
        revision: Long = 0,
        artworkRevision: String? = null,
        playCount: Long? = null,
    ): RemoteAlbumDto {
        val id = album.id.toString()
        val artistName = album.artistName.nonBlank()
        return RemoteAlbumDto(
            id = id,
            title = album.name.nonBlank(),
            albumArtist = artistName,
            artists = album.artistId?.let { listOf(RemoteArtistRef(it.toString(), artistName)) }.orEmpty(),
            year = album.year?.takeIf { it > 0 },
            songCount = album.trackCount.coerceAtLeast(0),
            artwork = artworkRevision?.nonBlank()?.let { RemoteArtworkRef(RemoteArtworkEntity.ALBUM.wireName, id, it) },
            playCount = playCount,
            revision = revision,
        )
    }

    fun artist(
        artist: Artist,
        revision: Long = 0,
        artworkRevision: String? = null,
        playCount: Long? = null,
    ): RemoteArtistDto {
        val id = artist.id.toString()
        return RemoteArtistDto(
            id = id,
            name = artist.name.nonBlank(),
            artwork = artworkRevision?.nonBlank()?.let { RemoteArtworkRef(RemoteArtworkEntity.ARTIST.wireName, id, it) },
            albumCount = artist.albumCount.coerceAtLeast(0),
            songCount = artist.trackCount.coerceAtLeast(0),
            playCount = playCount,
            revision = revision,
        )
    }

    fun genre(genre: Genre, revision: Long = 0, playCount: Long? = null): RemoteGenreDto = RemoteGenreDto(
        id = genre.id.toString(),
        name = genre.name.nonBlank(),
        songCount = genre.trackCount.coerceAtLeast(0),
        playCount = playCount,
        revision = revision,
    )

    /** Folders are logical IDs plus a display name; a full path passed by mistake is cut to its last segment. */
    fun folder(
        id: Long,
        displayName: String?,
        parentId: Long?,
        songCount: Int,
        revision: Long = 0,
    ): RemoteFolderDto = RemoteFolderDto(
        id = id.toString(),
        name = displayName?.let(::lastPathSegment)?.nonBlank(),
        parentId = parentId?.toString(),
        songCount = songCount.coerceAtLeast(0),
        revision = revision,
    )

    fun playlist(
        playlist: Playlist,
        revision: Long = 0,
        artworkRevision: String? = null,
        durationMs: Long = 0,
        description: String? = null,
        source: String? = null,
        syncState: String? = null,
        modifiedAtMs: Long? = null,
    ): RemotePlaylistDto {
        val id = playlist.id.toString()
        return RemotePlaylistDto(
            id = id,
            name = playlist.name.nonBlank(),
            description = description?.nonBlank(),
            artwork = artworkRevision?.nonBlank()?.let { RemoteArtworkRef(RemoteArtworkEntity.PLAYLIST.wireName, id, it) },
            createdAtMs = playlist.createdAtSec.takeIf { it > 0L }?.let { it * 1_000L },
            modifiedAtMs = modifiedAtMs,
            songCount = playlist.trackCount.coerceAtLeast(0),
            durationMs = durationMs.coerceAtLeast(0L),
            source = source,
            syncState = syncState,
            smart = playlist.isSmart,
            revision = revision,
        )
    }

    fun lyrics(songId: String, lyrics: Lyrics, revision: Long = 0): RemoteLyricsDto = when (lyrics) {
        is Lyrics.Synced -> RemoteLyricsDto(
            songId = songId,
            kind = RemoteLyricsKind.SYNCED,
            lines = lyrics.lines.mapIndexed { index, line ->
                RemoteLyricLineDto(id = index.toString(), text = line.text, timestampMs = line.startMs)
            },
            attribution = lyrics.attribution?.tags,
            revision = revision,
        )
        is Lyrics.Plain -> RemoteLyricsDto(
            songId = songId,
            kind = RemoteLyricsKind.PLAIN,
            text = lyrics.text,
            attribution = lyrics.attribution?.tags,
            revision = revision,
        )
        Lyrics.Instrumental, Lyrics.None -> RemoteLyricsDto(songId = songId, kind = RemoteLyricsKind.NONE, revision = revision)
    }
}

private fun String.nonBlank(): String? = trim().takeIf { it.isNotEmpty() }

private fun lastPathSegment(value: String): String =
    value.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')
