package com.tanos.inami.remote.host

import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.RemoteHostMetadataRow
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.createTestInamiDatabase
import com.tanos.inami.remote.protocol.RemoteEntityType
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteHostChangePlannerTest {
    private fun row(songId: Long, lyrics: Int = 10, image: String? = null, artist: Long? = 7) =
        RemoteHostMetadataRow(songId, artist, 1_000, lyrics, "LRCLIB", image)

    private fun List<RemoteHostChange>.invalidated() = filterIsInstance<RemoteHostChange.Invalidated>().map { it.entity }.toSet()
    private fun List<RemoteHostChange>.upserted(entity: RemoteEntityType) =
        filterIsInstance<RemoteHostChange.Upserted>().filter { it.entity == entity }.flatMap { it.ids }.toSet()

    @Test fun routinePlaybackNeverInvalidatesPlaylistsLyricsOrArtwork() {
        val changes = RemoteHostChangePlanner().run {
            forTables(setOf("play_events")) + forPlays(setOf(3L, 4L), listOf("smart:1"))
        }
        assertEquals(setOf(RemoteEntityType.HISTORY, RemoteEntityType.STATS), changes.invalidated())
        assertEquals(setOf("3", "4"), changes.upserted(RemoteEntityType.SONG))
        // Smart playlists can depend on play counts: only their items refresh, never the playlist catalog.
        assertEquals(setOf("smart:1"), changes.upserted(RemoteEntityType.PLAYLIST_ITEM))
    }

    @Test fun unjournaledHistoryInvalidatesSongsOnce() {
        val changes = RemoteHostChangePlanner().forPlays(null, emptyList())
        assertTrue(RemoteEntityType.SONG in changes.invalidated())
        assertTrue(changes.upserted(RemoteEntityType.SONG).isEmpty())
    }

    @Test fun metadataWritesNameOnlyChangedLyricsAndArtistImages() {
        val planner = RemoteHostChangePlanner()
        val first = planner.forMetadata(listOf(row(1), row(2, image = "https://img/a.jpg")), overflow = false)
        assertTrue(first.invalidated().isEmpty())
        assertEquals(setOf("1", "2"), first.upserted(RemoteEntityType.LYRICS))
        assertEquals(setOf("7"), first.upserted(RemoteEntityType.ARTIST))

        // Rewriting identical content (for example a repeated lookup) emits nothing.
        assertTrue(planner.forMetadata(listOf(row(1), row(2, image = "https://img/a.jpg")), overflow = false).isEmpty())

        val changed = planner.forMetadata(listOf(row(1, lyrics = 42), row(2, image = "https://img/b.jpg", artist = 9)), overflow = false)
        assertEquals(setOf("1"), changed.upserted(RemoteEntityType.LYRICS))
        assertEquals(setOf("9"), changed.upserted(RemoteEntityType.ARTIST))
    }

    @Test fun catalogTablesKeepCollectionMarkers() {
        val planner = RemoteHostChangePlanner()
        assertEquals(setOf(RemoteEntityType.SONG, RemoteEntityType.FOLDER, RemoteEntityType.ALBUM, RemoteEntityType.ARTIST,
            RemoteEntityType.GENRE, RemoteEntityType.PLAYLIST), planner.forTables(setOf("songs")).invalidated())
        assertEquals(setOf(RemoteEntityType.PLAYLIST), planner.forTables(setOf("playlist_songs")).invalidated())
        assertTrue(planner.forTables(setOf("metadata_cache", "play_events")).isEmpty())
    }

    @Test fun overflowFallsBackToMarkersAndForgetsFingerprints() {
        val planner = RemoteHostChangePlanner()
        planner.forMetadata(listOf(row(1)), overflow = false)
        assertEquals(setOf(RemoteEntityType.LYRICS, RemoteEntityType.ARTIST),
            planner.forMetadata(emptyList(), overflow = true).invalidated())
        assertEquals(setOf("1"), planner.forMetadata(listOf(row(1)), overflow = false).upserted(RemoteEntityType.LYRICS))
    }

    @Test fun fingerprintMemoryIsBounded() {
        val planner = RemoteHostChangePlanner(fingerprintCapacity = 2)
        planner.forMetadata(listOf(row(1), row(2), row(3)), overflow = false)
        // Song 1 was evicted, so it counts as new again; song 3 is still remembered.
        assertEquals(setOf("1"), planner.forMetadata(listOf(row(1), row(3)), overflow = false).upserted(RemoteEntityType.LYRICS))
    }

    @Test fun metadataChangeQueryReturnsRowsFromTheWatermark() = runBlocking<Unit> {
        val directory = Files.createTempDirectory("inami-host-changes-")
        val database = createTestInamiDatabase(directory.resolve("inami.db").toString())
        try {
            val songs = database.songDao()
            val artistId = database.artistDao().insert(com.tanos.inami.database.ArtistEntity(name = "Artist"))
            val songId = songs.insert(SongEntity(mediaUri = "file:///a.mp3", displayName = "a.mp3", title = "A",
                artist = "Artist", album = "Album", artistId = artistId, durationMs = 1000))
            val other = songs.insert(SongEntity(mediaUri = "file:///b.mp3", displayName = "b.mp3", title = "B",
                artist = "Artist", album = "Album", durationMs = 1000))
            val dao = database.metadataCacheDao()
            dao.upsert(MetadataCacheEntity(songId, lyrics = "la la", lyricsOrigin = "LRCLIB", fetchedAtEpochMs = 100))
            dao.upsert(MetadataCacheEntity(other, artistImageUrl = "https://img", fetchedAtEpochMs = 200))
            assertEquals(200L, dao.remoteWatermark())
            val since = dao.remoteChangesSince(150, 10)
            assertEquals(listOf(other), since.map { it.songId })
            val all = dao.remoteChangesSince(0, 10)
            assertEquals(5, all.first().lyricsLength)
            assertEquals(artistId, all.first().artistId)
            assertEquals(-1, all.last().lyricsLength)
            assertEquals(1, dao.remoteChangesSince(0, 1).size)
        } finally {
            database.close()
            directory.toFile().deleteRecursively()
        }
    }
}
