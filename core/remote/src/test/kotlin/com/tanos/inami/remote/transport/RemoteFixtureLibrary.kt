package com.tanos.inami.remote.transport

import com.tanos.inami.remote.protocol.RemoteAlbumDto
import com.tanos.inami.remote.protocol.RemoteAlbumRef
import com.tanos.inami.remote.protocol.RemoteArtistDto
import com.tanos.inami.remote.protocol.RemoteArtistRef
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.protocol.RemoteFolderDto
import com.tanos.inami.remote.protocol.RemoteGenreDto
import com.tanos.inami.remote.protocol.RemoteGenreRef
import com.tanos.inami.remote.protocol.RemoteHistoryEntryDto
import com.tanos.inami.remote.protocol.RemoteLyricLineDto
import com.tanos.inami.remote.protocol.RemoteLyricsDto
import com.tanos.inami.remote.protocol.RemoteLyricsKind
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemotePlaylistItemDto
import com.tanos.inami.remote.protocol.RemoteSongDto
import kotlin.random.Random

/**
 * Deterministic synthetic host library for Remote tests (FOCUS §85-86). Generated from a seed at test
 * time; no rows are stored in git. Includes the FOCUS §85 edge cases: long, CJK and emoji titles,
 * missing artwork, multiple artists, empty/huge/duplicate playlists, plain/synced/no lyrics,
 * unavailable songs and a very high play count.
 */
class RemoteFixtureLibrary(
    val revision: Long,
    val songs: List<RemoteSongDto>,
    val albums: List<RemoteAlbumDto>,
    val artists: List<RemoteArtistDto>,
    val genres: List<RemoteGenreDto>,
    val folders: List<RemoteFolderDto>,
    val playlists: List<RemotePlaylistDto>,
    val playlistItems: Map<String, List<RemotePlaylistItemDto>>,
    val lyrics: Map<String, RemoteLyricsDto>,
    val history: List<RemoteHistoryEntryDto>,
) {
    companion object {
        const val LONG_TITLE_LENGTH = 300
        const val HIGH_PLAY_COUNT = 1_000_000L
        const val HUGE_PLAYLIST_ID = "p0001"
        const val EMPTY_PLAYLIST_ID = "p0000"
        const val DUPLICATE_PLAYLIST_ID = "p0002"

        private val GENRE_NAMES = listOf("Pop", "Rock", "J-Pop", "Jazz", "Classical", "Electronic", "Hip-Hop", "Ambient")
        private val SPECIAL_ARTISTS = listOf("宇多田ヒカル", "Beyoncé", "🎵 Emoji Band")

        fun songId(index: Int): String = "s" + index.toString().padStart(6, '0')

        fun generate(seed: Long = 1L, songCount: Int = 1_000, revision: Long = 1L): RemoteFixtureLibrary {
            require(songCount >= 3) { "Fixture library needs at least 3 songs" }
            val random = Random(seed)

            val artists = List(maxOf(3, songCount / 10)) { index ->
                val id = "ar" + index.toString().padStart(5, '0')
                RemoteArtistDto(
                    id = id,
                    name = SPECIAL_ARTISTS.getOrElse(index) { "Artist $index" },
                    artwork = if (index % 5 == 4) null else RemoteArtworkRef("artist", id, "r$revision"),
                    revision = revision,
                )
            }
            val genres = GENRE_NAMES.mapIndexed { index, name ->
                RemoteGenreDto(id = "g$index", name = name, revision = revision)
            }
            val albums = List(maxOf(2, songCount / 12)) { index ->
                val id = "al" + index.toString().padStart(5, '0')
                val artist = artists[index % artists.size]
                RemoteAlbumDto(
                    id = id,
                    title = if (index == 0) "初恋" else "Album $index",
                    albumArtist = artist.name,
                    artists = listOf(RemoteArtistRef(artist.id, artist.name)),
                    year = 1970 + index % 55,
                    artwork = if (index % 7 == 6) null else RemoteArtworkRef("album", id, "r$revision"),
                    revision = revision,
                )
            }
            val folders = listOf(RemoteFolderDto(id = "f0", name = "Music", revision = revision)) +
                (1..8).map { RemoteFolderDto(id = "f$it", name = "Folder $it", parentId = "f0", revision = revision) }

            val songs = List(songCount) { index ->
                val id = songId(index)
                val songArtists = List(if (index % 10 == 0) 3 else 1) { k -> artists[(index + k * 7) % artists.size] }
                    .distinctBy { it.id }
                    .map { RemoteArtistRef(it.id, it.name) }
                val album = albums[index % albums.size]
                val genre = genres[index % genres.size]
                RemoteSongDto(
                    id = id,
                    title = when (index) {
                        0 -> "Long title ".repeat(LONG_TITLE_LENGTH / 10).take(LONG_TITLE_LENGTH)
                        1 -> "夜に駆ける"
                        2 -> "Sunshine ☀️🌈"
                        else -> "Song $index"
                    },
                    artists = songArtists,
                    album = RemoteAlbumRef(album.id, album.title),
                    albumArtist = album.albumArtist,
                    year = album.year,
                    genres = listOf(RemoteGenreRef(genre.id, genre.name)),
                    folderId = "f${1 + index % 8}",
                    trackNumber = 1 + index % 12,
                    discNumber = 1,
                    durationMs = random.nextLong(60_000L, 420_001L),
                    dateAddedMs = 1_600_000_000_000L + index * 60_000L,
                    lastPlayedMs = 1_700_000_000_000L + random.nextLong(0L, 10_000_000_000L),
                    playCount = if (index == 3) HIGH_PLAY_COUNT else random.nextLong(0L, 500L),
                    favourite = random.nextInt(10) == 0,
                    available = index % 97 != 5,
                    artwork = if (index % 13 == 0) null else RemoteArtworkRef("song", id, "r$revision"),
                    revision = revision,
                )
            }

            fun items(playlistId: String, songIds: List<String>) = songIds.mapIndexed { position, songId ->
                RemotePlaylistItemDto(itemId = "$playlistId-i$position", songId = songId, position = position)
            }
            val playlistItems = linkedMapOf(
                EMPTY_PLAYLIST_ID to emptyList<RemotePlaylistItemDto>(),
                HUGE_PLAYLIST_ID to items(HUGE_PLAYLIST_ID, songs.take(5_000).map { it.id }),
                DUPLICATE_PLAYLIST_ID to items(DUPLICATE_PLAYLIST_ID, listOf(songId(0), songId(1), songId(0))),
                "p0003" to items("p0003", List(25) { songs[random.nextInt(songs.size)].id }),
            )
            val playlistNames = mapOf(
                EMPTY_PLAYLIST_ID to "Empty",
                HUGE_PLAYLIST_ID to "Huge",
                DUPLICATE_PLAYLIST_ID to "Duplicates",
                "p0003" to "Mix 🎧",
            )
            val playlists = playlistItems.map { (id, entries) ->
                RemotePlaylistDto(
                    id = id,
                    name = playlistNames.getValue(id),
                    artwork = if (entries.isEmpty()) null else RemoteArtworkRef("playlist", id, "r$revision"),
                    songCount = entries.size,
                    durationMs = entries.sumOf { entry -> songs[entry.songId.drop(1).toInt()].durationMs },
                    revision = revision,
                )
            }

            val lyrics = mapOf(
                songId(0) to RemoteLyricsDto(songId(0), RemoteLyricsKind.PLAIN, text = "Plain lyric\nSecond line", revision = revision),
                songId(1) to RemoteLyricsDto(
                    songId(1),
                    RemoteLyricsKind.SYNCED,
                    lines = listOf(
                        RemoteLyricLineDto("0", "夜に駆ける", timestampMs = 0),
                        RemoteLyricLineDto("1", "Second line", timestampMs = 4_000),
                    ),
                    revision = revision,
                ),
                songId(2) to RemoteLyricsDto(songId(2), RemoteLyricsKind.NONE, revision = revision),
            )
            val history = List(minOf(50, songCount)) { index ->
                RemoteHistoryEntryDto(
                    id = "h$index",
                    songId = songId(index),
                    playedAtMs = 1_700_000_000_000L + index * 180_000L,
                    revision = revision,
                )
            }

            return RemoteFixtureLibrary(revision, songs, albums, artists, genres, folders, playlists, playlistItems, lyrics, history)
        }
    }
}
