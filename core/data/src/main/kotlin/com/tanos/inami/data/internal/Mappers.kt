package com.tanos.inami.data.internal

import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.database.CommentEntity
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistImportLogWithItems
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.database.ArtistPlayCountRow
import com.tanos.inami.database.GenreCountRow
import com.tanos.inami.database.SongPlayCountRow
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.PlayEvent
import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportItem
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongPlayCount
import com.tanos.inami.model.SongListItem
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.TrackComment
import com.tanos.inami.database.SongListRow

fun SongListRow.toSongListItem(): SongListItem = SongListItem(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUri = artworkUri,
    year = year,
    trackNumber = trackNumber,
    sizeBytes = sizeBytes,
    dateAddedSec = dateAddedSec,
    playCount = playCount,
    lastPlayedSec = lastPlayedSec,
)

fun SongListRow.toSong(): Song = Song(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUri = artworkUri,
    sourceUri = mediaUri,
    year = year ?: 0,
    trackNumber = trackNumber ?: 0,
    sizeBytes = sizeBytes,
    dateAddedSec = dateAddedSec,
).withLibraryStream()

fun SongEntity.toSong(genres: List<String> = emptyList()): Song = Song(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    trackNumber = trackNumber ?: 0,
    year = year ?: 0,
    genres = genres,
    artworkUri = artworkUri,
    sourceUri = mediaUri,
    source = SongSource.LOCAL,
    trackGainDb = trackGainDb,
    albumGainDb = albumGainDb,
    mimeType = mimeType.takeIf { it.isNotBlank() },
    sizeBytes = sizeBytes,
    bitrate = bitrate,
    sampleRate = sampleRate,
    discNumber = discNumber ?: 0,
    dateAddedSec = dateAddedSec,
    albumId = albumId,
).withLibraryStream()

/** A library row holding an online song plays like any streamed song: from its source URL, resolved on demand. */
fun Song.withLibraryStream(): Song {
    val target = LibraryStreams.parse(sourceUri) ?: return this
    return copy(
        sourceUri = target.sourceUrl,
        source = SongSource.STREAM,
        streamSourceUrl = target.sourceUrl,
        streamSourceBackend = target.backend,
    )
}

fun Song.toEntity(): SongEntity = SongEntity(
    id = id,
    mediaUri = sourceUri,
    displayName = title,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    trackNumber = trackNumber,
    year = year,
    artworkUri = artworkUri,
    trackGainDb = trackGainDb,
    albumGainDb = albumGainDb,
    dateAddedSec = dateAddedSec,
)

fun PlaylistEntity.toPlaylist(
    trackCount: Int = 0,
    artworkUris: List<String> = emptyList(),
    importLog: PlaylistImportLog? = null,
): Playlist =
    Playlist(
        id = id,
        name = name,
        createdAtSec = createdAtSec,
        isSmart = isSmart,
        trackCount = trackCount,
        artworkUris = artworkUris,
        importLog = importLog,
    )

fun PlaylistImportLogWithItems.toModel(): PlaylistImportLog = PlaylistImportLog(
    sourceName = log.sourceName,
    importedAtSec = log.importedAtSec,
    items = items.sortedBy { it.position }.map {
        PlaylistImportItem(
            sourceEntry = it.sourceEntry,
            matchedSongId = it.matchedSongId,
            matchedTitle = it.matchedTitle,
            matchedArtist = it.matchedArtist,
            matchScore = it.matchScore,
        )
    },
)

fun PlayEvent.toEntity(): PlayEventEntity = PlayEventEntity(
    id = id,
    songId = songId,
    playedAtSec = playedAtSec,
    msPlayed = msPlayed,
    completed = completed,
    title = title,
    artist = artist,
    durationMs = durationMs,
    sourceUrl = sourceUrl,
)

fun SongPlayCountRow.toModel(): SongPlayCount = SongPlayCount(
    songId = songId,
    title = title,
    playCount = playCount,
    lastPlayedSec = lastPlayedSec,
)

fun ArtistPlayCountRow.toModel(): ArtistPlayCount = ArtistPlayCount(
    artistId = artistId,
    name = name,
    playCount = playCount,
)

fun GenreCountRow.toModel(): GenrePlayCount = GenrePlayCount(
    genre = tag,
    playCount = playCount,
)

fun CommentEntity.toModel(): TrackComment = TrackComment(
    id = id,
    trackId = trackId,
    positionMs = positionMs,
    author = author,
    body = body,
    createdAtSec = createdAtSec,
    remoteId = remoteId,
    synced = synced,
)

fun MetadataCacheEntity.genreList(): List<String> =
    genres.split(',').map { it.trim() }.filter { it.isNotEmpty() }
