package com.tanos.inami.remote.host

import com.tanos.inami.model.Album
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemoteSharingSettings
import com.tanos.inami.model.Song
import com.tanos.inami.remote.host.RemoteHostTestFixtures.access
import com.tanos.inami.remote.protocol.RemoteArtistRef
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.protocol.RemoteDeviceInfo
import com.tanos.inami.remote.protocol.RemoteFolderDto
import com.tanos.inami.remote.protocol.RemoteHistoryEntryDto
import com.tanos.inami.remote.protocol.RemoteLyricsDto
import com.tanos.inami.remote.protocol.RemoteLyricsKind
import com.tanos.inami.remote.protocol.RemotePlatform
import com.tanos.inami.remote.protocol.RemotePlaybackSnapshot
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemoteProtocol
import com.tanos.inami.remote.protocol.RemoteRevisions
import com.tanos.inami.remote.protocol.RemoteSongDto
import com.tanos.inami.remote.protocol.RemoteStatsDto
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteRedactorTest {
    private val localSong = Song(
        id = 42,
        title = "Title",
        artist = "Artist",
        album = "Album",
        durationMs = 200_000,
        trackNumber = 3,
        year = 2020,
        genres = listOf("Pop"),
        artworkUri = "/storage/emulated/0/Music/cover.jpg",
        sourceUri = "content://media/external/audio/media/42",
        streamSourceUrl = "https://cdn.example.invalid/stream",
        discNumber = 1,
        dateAddedSec = 1_700_000_000,
    )

    private val hostSong: RemoteSongDto = RemoteHostMappers.song(
        localSong,
        RemoteHostSongFacts(
            artists = listOf(RemoteArtistRef("7", "Artist")),
            albumId = 9,
            folderId = 3,
            playCount = 12,
            lastPlayedMs = 1_700_000_500_000,
            favourite = true,
            artworkRevision = "a1b2c3",
            providerIds = mapOf("musicbrainz" to "0f1e2d3c", "leak" to "content://evil/1"),
            revision = 5,
        ),
    )

    private fun json(song: RemoteSongDto): String = RemoteProtocol.json.encodeToString(RemoteSongDto.serializer(), song)

    /**
     * Field names that would carry a location: exactly path/uri/url/location, or a camelCase
     * `...Path`/`...Uri`/`...Url`/`...Location` suffix. Plain substrings are not enough ("favourite").
     */
    private fun isLocationFieldName(key: String): Boolean =
        key.lowercase() in setOf("path", "uri", "url", "location") ||
            listOf("Path", "Uri", "Url", "Location").any { key.endsWith(it) }

    private fun keysOf(element: JsonElement): Set<String> = when (element) {
        is JsonObject -> element.keys + element.values.flatMap { keysOf(it) }
        is JsonArray -> element.flatMap { keysOf(it) }.toSet()
        else -> emptySet()
    }

    @Test
    fun domainMappingDropsLocalLocations() {
        val wire = json(hostSong)
        assertFalse(wire.contains("/storage/"))
        assertFalse(wire.contains("media/external"))
        assertFalse(wire.contains("cdn.example.invalid"))
        assertEquals("42", hostSong.id)
        assertEquals("9", hostSong.album?.id)
        assertEquals("song", hostSong.artwork?.entity)
        assertEquals("a1b2c3", hostSong.artwork?.revision)
    }

    @Test
    fun redactedSongJsonHasNoLocationValuesOrPathFields() {
        val redacted = RemoteRedactor.song(hostSong, access(RemoteAccessLevel.FULL_CONTROL))
        val wire = json(redacted)
        assertFalse(wire.contains("/storage/"))
        assertFalse(wire.contains("content://"))
        val keys = keysOf(RemoteProtocol.json.parseToJsonElement(wire))
        assertTrue(keys.toString(), keys.none { isLocationFieldName(it) })
        assertEquals(mapOf("musicbrainz" to "0f1e2d3c"), redacted.lookupIdentity?.providerIds)
    }

    @Test
    fun metadataOffLeavesOnlyStableIdentity() {
        val clientAccess = access(
            RemoteAccessLevel.FULL_CONTROL,
            RemoteSharingSettings(sendMetadata = false, allowLookupIdentity = false),
        )
        val redacted = RemoteRedactor.song(hostSong, clientAccess)
        assertEquals("42", redacted.id)
        assertEquals("42", redacted.mediaId)
        assertEquals(200_000L, redacted.durationMs)
        assertNull(redacted.title)
        assertTrue(redacted.artists.isEmpty())
        assertNull(redacted.album)
        assertNull(redacted.albumArtist)
        assertNull(redacted.year)
        assertTrue(redacted.genres.isEmpty())
        assertNull(redacted.trackNumber)
        assertNull(redacted.discNumber)
        assertNull(redacted.dateAddedMs)
        assertNull(redacted.lookupIdentity)
        val wire = json(redacted)
        assertFalse(wire.contains("\"Title\""))
        assertFalse(wire.contains("\"Artist\""))
        assertFalse(wire.contains("\"Album\""))
    }

    @Test
    fun lookupIdentityCanBeSharedWithoutFullMetadata() {
        val clientAccess = access(
            RemoteAccessLevel.FULL_CONTROL,
            RemoteSharingSettings(sendMetadata = false, allowLookupIdentity = true),
        )
        val redacted = RemoteRedactor.song(hostSong, clientAccess)
        assertNull(redacted.title)
        assertEquals("Title", redacted.lookupIdentity?.lookupTitle)
        assertEquals(listOf("Artist"), redacted.lookupIdentity?.lookupArtists)
    }

    @Test
    fun historyOffRemovesCountsLastPlayedAndHistoryCollections() {
        val clientAccess = access(
            RemoteAccessLevel.LIBRARY,
            RemoteSharingSettings(sendListeningHistory = false, sendPlayStatistics = false),
        )
        val redacted = RemoteRedactor.song(hostSong, clientAccess)
        assertNull(redacted.playCount)
        assertNull(redacted.lastPlayedMs)
        assertNull(RemoteRedactor.history(RemoteHistoryEntryDto("h1", "42", playedAtMs = 1), clientAccess))
        assertNull(RemoteRedactor.stats(RemoteStatsDto(recentSongIds = listOf("42"), topSongIds = listOf("42")), clientAccess))
        assertEquals(0L, RemoteRedactor.revisions(RemoteRevisions(library = 3, history = 9), clientAccess).history)

        val album = RemoteRedactor.album(RemoteHostMappers.album(Album(9, "Album", 7, "Artist"), playCount = 4), clientAccess)
        assertNull(album.playCount)
        assertEquals("Album", album.title)
    }

    @Test
    fun playStatisticsCanBeSharedWithoutListeningHistory() {
        val clientAccess = access(
            RemoteAccessLevel.LIBRARY,
            RemoteSharingSettings(sendListeningHistory = false, sendPlayStatistics = true),
        )
        val redacted = RemoteRedactor.song(hostSong, clientAccess)
        assertEquals(12L, redacted.playCount)
        assertNull(redacted.lastPlayedMs)

        val stats = RemoteRedactor.stats(RemoteStatsDto(recentSongIds = listOf("1"), topSongIds = listOf("2")), clientAccess)
        assertNotNull(stats)
        assertTrue(stats!!.recentSongIds.isEmpty())
        assertEquals(listOf("2"), stats.topSongIds)
    }

    @Test
    fun playbackOnlyClientSeesNowPlayingButNotLibraryDetails() {
        val clientAccess = access(RemoteAccessLevel.PLAYBACK_ONLY)
        val redacted = RemoteRedactor.song(hostSong, clientAccess)
        assertNull(redacted.favourite)
        assertNull(redacted.folderId)
        assertNull(redacted.playCount)
        assertNull(redacted.lastPlayedMs)
        assertEquals("Title", redacted.title)

        val bootstrap = RemoteRedactor.bootstrap(
            identity = RemoteDeviceInfo("host", "Galaxy S24+", RemotePlatform.ANDROID),
            serverVersion = "1.0",
            access = clientAccess,
            hostRevisions = RemoteRevisions(library = 10, playlists = 4, queue = 7),
            hostPlayback = RemotePlaybackSnapshot(playing = true, currentMediaId = "42", currentSong = hostSong),
        )
        assertEquals(0L, bootstrap.revisions.library)
        assertEquals(0L, bootstrap.revisions.playlists)
        assertEquals(7L, bootstrap.revisions.queue)
        assertEquals("Title", bootstrap.playback.currentSong?.title)
        assertNull(bootstrap.playback.currentSong?.favourite)
        assertNull(bootstrap.playback.currentSong?.playCount)
        assertTrue(bootstrap.capabilities.playback)
        assertFalse(bootstrap.capabilities.libraryBrowsing)
        assertEquals(clientAccess.permissions, bootstrap.permissions.granted)
    }

    @Test
    fun artworkAndLyricsFollowSharingSettings() {
        val clientAccess = access(
            RemoteAccessLevel.FULL_CONTROL,
            RemoteSharingSettings(sendArtwork = false, sendLyrics = false),
        )
        assertNull(RemoteRedactor.song(hostSong, clientAccess).artwork)
        assertNull(RemoteRedactor.lyrics(RemoteLyricsDto("42", RemoteLyricsKind.PLAIN, text = "la"), clientAccess))
    }

    @Test
    fun locationLikeArtworkIsDroppedAndLocationIdsAreRejected() {
        val clientAccess = access(RemoteAccessLevel.FULL_CONTROL)
        val base64Revision = hostSong.copy(artwork = RemoteArtworkRef("song", "42", "ab/cd+ef=="))
        assertNull(RemoteRedactor.song(base64Revision, clientAccess).artwork)

        val unknownEntity = hostSong.copy(artwork = RemoteArtworkRef("file", "42", "a1"))
        assertNull(RemoteRedactor.song(unknownEntity, clientAccess).artwork)

        try {
            RemoteRedactor.song(hostSong.copy(id = "/storage/emulated/0/a.mp3", mediaId = "1"), clientAccess)
            throw AssertionError("Path-like ID accepted")
        } catch (expected: IllegalArgumentException) {
            assertFalse(expected.message.orEmpty().contains("/storage/"))
        }
    }

    @Test
    fun foldersExposeOnlyLogicalIdsAndDisplayNames() {
        val folder = RemoteHostMappers.folder(id = 3, displayName = "/storage/emulated/0/Music/", parentId = 1, songCount = 10)
        assertEquals("Music", folder.name)
        assertEquals("3", folder.id)
        assertEquals("1", folder.parentId)

        val library = access(RemoteAccessLevel.LIBRARY)
        val noMetadata = access(RemoteAccessLevel.LIBRARY, RemoteSharingSettings(sendMetadata = false))
        assertEquals("Music", RemoteRedactor.folder(folder, library).name)
        assertNull(RemoteRedactor.folder(RemoteFolderDto("3", name = "a/b"), library).name)
        assertNull(RemoteRedactor.folder(folder, noMetadata).name)
    }

    @Test
    fun playlistMappingDropsArtworkUrisAndImportLogs() {
        val playlist = Playlist(
            id = 5,
            name = "Road trip",
            createdAtSec = 1_700_000_000,
            trackCount = 12,
            artworkUris = listOf("content://media/external/images/1"),
            customArtworkUri = "/storage/emulated/0/Pictures/cover.png",
        )
        val dto = RemoteHostMappers.playlist(playlist, revision = 2, artworkRevision = "ff00")
        val wire = RemoteProtocol.json.encodeToString(
            RemotePlaylistDto.serializer(),
            RemoteRedactor.playlist(dto, access(RemoteAccessLevel.FULL_CONTROL)),
        )
        assertFalse(wire.contains("content://"))
        assertFalse(wire.contains("/storage/"))
        assertEquals("playlist", dto.artwork?.entity)
        assertEquals(1_700_000_000_000L, dto.createdAtMs)
    }

    @Test
    fun lyricsMapToProtocolKinds() {
        val synced = RemoteHostMappers.lyrics("42", Lyrics.Synced(listOf(LyricLine(1_000, "one"), LyricLine(2_000, "two"))))
        assertEquals(RemoteLyricsKind.SYNCED, synced.kind)
        assertEquals(listOf(1_000L, 2_000L), synced.lines.map { it.timestampMs })
        assertEquals(RemoteLyricsKind.PLAIN, RemoteHostMappers.lyrics("42", Lyrics.Plain("text")).kind)
        assertEquals(RemoteLyricsKind.NONE, RemoteHostMappers.lyrics("42", Lyrics.Instrumental).kind)
        assertEquals(RemoteLyricsKind.NONE, RemoteHostMappers.lyrics("42", Lyrics.None).kind)
    }

    @Test
    fun metadataOffRedactsPlaylistDescriptiveFields() {
        val dto = RemotePlaylistDto(
            id = "5",
            name = "Road trip",
            description = "Summer",
            artwork = RemoteArtworkRef("playlist", "5", "ff00"),
            createdAtMs = 1,
            modifiedAtMs = 2,
            songCount = 12,
            durationMs = 3_600_000,
            source = "LOCAL",
            syncState = "SYNCED",
            smart = true,
            revision = 4,
        )
        val redacted = RemoteRedactor.playlist(
            dto,
            access(RemoteAccessLevel.FULL_CONTROL, RemoteSharingSettings(sendMetadata = false)),
        )
        assertNull(redacted.name)
        assertNull(redacted.description)
        assertNull(redacted.createdAtMs)
        assertNull(redacted.modifiedAtMs)
        assertNull(redacted.source)
        assertNull(redacted.syncState)
        assertEquals("5", redacted.id)
        assertEquals(12, redacted.songCount)
        assertEquals(3_600_000L, redacted.durationMs)
        assertTrue(redacted.smart)
        assertEquals(4L, redacted.revision)
        assertEquals(dto.artwork, redacted.artwork)

        val shared = RemoteRedactor.playlist(dto, access(RemoteAccessLevel.FULL_CONTROL))
        assertEquals(dto, shared)
    }

    @Test
    fun locationFieldNameCheckIsNarrow() {
        listOf("path", "uri", "url", "sourceUri", "filePath", "artworkUrl", "location").forEach {
            assertTrue(it, isLocationFieldName(it))
        }
        listOf("favourite", "duration", "durationMs", "lookupIdentity", "id", "entity").forEach {
            assertFalse(it, isLocationFieldName(it))
        }
    }

    @Test
    fun locationDetection() {
        listOf(
            "/storage/emulated/0/a.mp3",
            "content://media/1",
            "content:media",
            "file:///C:/Music/a.mp3",
            "C:\\Users\\me\\Music",
            "c:/music",
            "https://example.invalid/a",
            "a/b",
        ).forEach { assertTrue(it, RemoteRedactor.isLocationLike(it)) }
        listOf("42", "0f1e2d3c", "spotify:track:abc", "a1b2-c3_d4", "dQw4w9WgXcQ").forEach {
            assertFalse(it, RemoteRedactor.isLocationLike(it))
        }
    }
}
