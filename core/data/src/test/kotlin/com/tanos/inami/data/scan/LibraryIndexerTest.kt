package com.tanos.inami.data.scan

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.impl.FavoritesRepositoryImpl
import com.tanos.inami.data.impl.SongLinksImpl
import com.tanos.inami.data.internal.ReplayGainReader
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistSongEntity
import com.tanos.inami.model.DuplicateRules
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LibraryIndexerTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), InamiDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val songs = db.songDao()
    private val mediaStore = mockk<MediaStoreScanner> { coEvery { fileKeys() } returns emptyMap() }
    private val favorites = FavoritesRepositoryImpl(PreferenceDataStoreFactory.create { File.createTempFile("likes", ".preferences_pb") })
    private val links = SongLinksImpl(db.playlistDao(), favorites)
    private val indexer = LibraryIndexer(
        songDao = songs,
        artistDao = db.artistDao(),
        albumDao = db.albumDao(),
        genreCurator = mockk(relaxed = true),
        replayGainReader = mockk<ReplayGainReader> { every { read(any()) } returns ReplayGainReader.Gains(null, null) },
        embeddedTagReader = mockk(relaxed = true) {
            every { enrich(any()) } answers { firstArg() }
            every { isUsableArtwork(any()) } returns true
        },
        mediaStoreScanner = mediaStore,
        songLinks = links,
        phoneChange = mockk(relaxed = true),
        ioDispatcher = Dispatchers.IO,
    )

    @After
    fun tearDown() = db.close()

    private val everything = ScanCoverage(mediaStore = true, folders = true)
    private val foldersOnly = ScanCoverage(mediaStore = false, folders = true)
    private val mediaStoreOnly = ScanCoverage(mediaStore = true, folders = false)

    @Test
    fun `a scan of one source keeps the songs of the other`() = runBlocking {
        indexer.index(listOf(own, downloaded), everything)

        assertEquals(0, indexer.index(listOf(downloaded), foldersOnly).removed)
        assertEquals(0, indexer.index(listOf(own), mediaStoreOnly).removed)
        assertEquals(setOf(own.id, downloaded.id), shown())
    }

    @Test
    fun `a file missing from its own source goes and comes back as the same song`() = runBlocking {
        indexer.index(listOf(own, downloaded), everything)
        songs.update(songs.getById(downloaded.id)!!.copy(title = "Better title"))

        assertEquals(1, indexer.index(emptyList(), foldersOnly).removed)
        assertEquals(setOf(own.id), shown())
        assertEquals(1, indexer.index(listOf(downloaded), foldersOnly).added)
        assertEquals("Better title", songs.getById(downloaded.id)!!.title)
        assertEquals(setOf(own.id, downloaded.id), shown())
    }

    @Test
    fun `a folder that can't be opened keeps its songs`() = runBlocking {
        indexer.index(listOf(downloaded), everything)
        indexer.index(emptyList(), foldersOnly.copy(unreadable = setOf("$TREE/document/")))
        assertEquals(setOf(downloaded.id), shown())
    }

    @Test
    fun `an unreadable folder inside a picked one keeps only its own songs`() = runBlocking {
        val inside = picked("Albums%2FOne")
        val beside = picked("AlbumsTwo")
        indexer.index(listOf(inside, beside), everything)

        indexer.index(emptyList(), foldersOnly.copy(unreadable = setOf("$TREE/document/primary%3AMusic%2FAlbums%2F")))

        assertEquals(setOf(inside.id), shown())
    }

    @Test
    fun `a scan leaves recycled songs in the bin`() = runBlocking {
        indexer.index(listOf(own, downloaded), everything)
        songs.recycle(listOf(own.id), deletedAtSec = 5)

        indexer.index(listOf(own, downloaded), everything)
        indexer.refreshOnLaunch(listOf(own))
        assertEquals(setOf(downloaded.id), shown())
        assertEquals(listOf(own.id), songs.recycledIds(listOf(own.id)))
    }

    @Test
    fun `two rows of one file are one song even when their tags differ`() = runBlocking {
        val listed = own.copy(id = 9, sourceUri = "content://media/external/audio/media/9", title = "Untagged")
        coEvery { mediaStore.fileKeys() } returns mapOf(9L to "primary:music/inami/song.flac")
        indexer.index(listOf(listed, downloaded), everything)

        assertEquals(1, indexer.hideDuplicates(DuplicateRules()))
        assertEquals("the downloaded row stays, so its audio isn't measured again", setOf(downloaded.id), shown())
        indexer.hideDuplicates(DuplicateRules())
        assertEquals(setOf(downloaded.id), shown())
        assertEquals("a hidden copy is not a new song", 0, indexer.index(listOf(listed, downloaded), everything).added)
        assertEquals(1, shown().size)
    }

    @Test
    fun `without audio access the picked folder's copy is the one that shows`() = runBlocking {
        val listed = own.copy(id = 9, sourceUri = "content://media/external/audio/media/9", title = "Downloaded")
        val appMade = own.copy(id = 10, sourceUri = "content://media/external/audio/media/10", title = "Ours")
        coEvery { mediaStore.fileKeys() } returns mapOf(9L to "primary:music/inami/song.flac")
        indexer.index(listOf(listed, downloaded, own, appMade), everything)
        indexer.hideDuplicates(DuplicateRules())

        coEvery { mediaStore.fileKeys() } returns emptyMap()
        assertEquals("hidden copies are out of reach too", 2, songs.limitMediaStoreSongs(setOf(appMade.id)))
        indexer.hideDuplicates(DuplicateRules())
        assertEquals(setOf(downloaded.id, appMade.id), playable())

        indexer.index(emptyList(), foldersOnly)
        indexer.index(listOf(downloaded))
        indexer.hideDuplicates(DuplicateRules())
        assertEquals("a folder added again plays", setOf(downloaded.id, appMade.id), playable())
        assertEquals(0, songs.limitMediaStoreSongs(setOf(appMade.id)))

        songs.markAllAvailable()
        coEvery { mediaStore.fileKeys() } returns mapOf(9L to "primary:music/inami/song.flac")
        indexer.hideDuplicates(DuplicateRules())
        assertEquals("access given back shows one copy", setOf(downloaded.id, own.id, appMade.id), playable())
    }

    @Test
    fun `a playlist plays the picked folder's copy while audio access is off`() = runBlocking {
        val listed = own.copy(id = 9, sourceUri = "content://media/external/audio/media/9", title = "Downloaded")
        indexer.index(listOf(listed, own, downloaded), everything)
        val playlists = db.playlistDao()
        val mix = playlists.insertPlaylist(PlaylistEntity(name = "Mix", createdAtSec = 1))
        playlists.insertMembers(listOf(PlaylistSongEntity(mix, listed.id, 0), PlaylistSongEntity(mix, own.id, 1)))

        songs.limitMediaStoreSongs(emptySet())
        indexer.hideDuplicates(DuplicateRules())
        val tracks = playlists.observePlaylistTracks(mix).first()
        assertEquals(listOf(listed.id, own.id), tracks.map { it.id })
        assertEquals(listOf(downloaded.sourceUri, own.sourceUri), tracks.map { it.mediaUri })
        assertEquals("only the song without another copy is lost", listOf(own.id), playlists.observeUnavailablePlaylistSongIds(mix).first())

        songs.markAllAvailable()
        assertEquals(listOf(listed.sourceUri, own.sourceUri), playlists.observePlaylistTracks(mix).first().map { it.mediaUri })
        assertEquals(emptyList<Long>(), playlists.observeUnavailablePlaylistSongIds(mix).first())
    }

    @Test
    fun `a quiet scan reports nothing`() = runBlocking {
        indexer.index(listOf(own), quiet = true)
        assertEquals(ScanState.Idle, indexer.scanState.value)
        assertEquals(setOf(own.id), shown())
    }

    @Test
    fun `a scan after a change notices deleted and changed files`() = runBlocking {
        val other = item(2, "content://media/external/audio/media/2", "Other")
        indexer.index(listOf(own, other), everything)

        indexer.refreshOnLaunch(listOf(own.copy(title = "Renamed", dateModifiedSec = 99)), removal = mediaStoreOnly)

        assertEquals(setOf(own.id), shown())
        assertEquals("Renamed", songs.getById(own.id)?.title)
    }

    @Test
    fun `the date a song was added is kept, and filled in where it was missing`() = runBlocking {
        indexer.index(listOf(own.copy(dateAddedSec = 50)), everything)
        indexer.index(listOf(own.copy(dateAddedSec = 70, dateModifiedSec = 70)), everything)
        assertEquals(50L, songs.getById(own.id)?.dateAddedSec)

        songs.update(songs.getById(own.id)!!.copy(dateAddedSec = 0))
        indexer.index(listOf(own.copy(dateAddedSec = 70, dateModifiedSec = 70)), everything)
        assertEquals(70L, songs.getById(own.id)?.dateAddedSec)
    }

    @Test
    fun `two files whose addresses give the same number are both songs`() = runBlocking {
        val first = picked("Aa")
        val second = picked("BB")
        assertEquals("the test needs a clash", first.id, second.id)

        repeat(2) { indexer.index(listOf(first, second), everything) }
        val ids = songs.getAllActive().associate { it.mediaUri to it.id }
        assertEquals(2, ids.size)

        indexer.index(listOf(second), everything)
        assertEquals("a song keeps its number when the other one goes", ids[second.sourceUri], songs.getAllActive().single().id)
        songs.deleteByIds(listOf(first.id))
        indexer.index(listOf(second), everything)
        assertEquals(ids[second.sourceUri], songs.getAllActive().single().id)
    }

    @Test
    fun `a cover found in a later part reaches the songs before it`() = runBlocking {
        val many = (1L..300L).map { item(it, "content://media/external/audio/media/$it", "Song $it").copy(artworkUri = null) }
        val covered = item(301, "content://media/external/audio/media/301", "Covered").copy(artworkUri = "content://cover/1")
        indexer.index(many + covered, everything)
        assertEquals(setOf<String?>("content://cover/1"), songs.getAllActive().mapTo(HashSet()) { it.artworkUri })
    }

    @Test
    fun `a file that replaces a stream takes over its playlists, like and plays`() = runBlocking {
        indexer.index(listOf(own, downloaded), everything)
        val playlists = db.playlistDao()
        val mix = playlists.insertPlaylist(PlaylistEntity(name = "Mix", createdAtSec = 1))
        playlists.insertMembers(listOf(PlaylistSongEntity(mix, own.id, 0)))
        db.playStatsDao().recordPlay(PlayEventEntity(songId = own.id, playedAtSec = 5, msPlayed = 9, completed = true))
        favorites.setFavorite(own.id, true)

        indexer.replaceStream(streamId = own.id, localId = downloaded.id)

        assertEquals(listOf(downloaded.id), playlists.observePlaylistTracks(mix).first().map { it.id })
        assertEquals(listOf(downloaded.id), db.playStatsDao().allEvents().map { it.songId })
        assertEquals(setOf(downloaded.id), favorites.observeFavorites().first())
    }

    private fun picked(name: String) = "$TREE/document/primary%3AMusic%2F$name.flac".let { item(folderSongId(it), it, name) }

    private suspend fun shown() = songs.getAllActive().mapTo(HashSet()) { it.id }

    private suspend fun playable() = songs.getAllActive().filterNot { it.isUnavailable }.mapTo(HashSet()) { it.id }

    private val own = item(1, "content://media/external/audio/media/1", "Mine")
    private val downloaded = item(-7, "$TREE/document/primary%3AMusic%2Finami%2Fsong.flac", "Downloaded")

    private fun item(id: Long, uri: String, title: String) = RawScanItem(
        id = id,
        displayName = "$title.flac",
        title = title,
        artist = "Artist",
        album = "Album",
        durationMs = 200_000,
        trackNumber = 1,
        year = 2020,
        sourceUri = uri,
        artworkUri = null,
        dateModifiedSec = 10,
        sizeBytes = 1_000_000,
    )

    private companion object {
        const val TREE = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2Finami"
    }
}
