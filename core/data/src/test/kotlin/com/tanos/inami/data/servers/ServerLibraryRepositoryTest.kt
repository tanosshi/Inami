package com.tanos.inami.data.servers

import android.app.Application
import androidx.room.Room
import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.MusicServerException
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.data.MusicServerRepository
import com.tanos.inami.data.TaildriveRepository
import com.tanos.inami.data.impl.ServerLibraryRepositoryImpl
import com.tanos.inami.data.internal.ReplayGainReader
import com.tanos.inami.data.scan.LibraryIndexer
import com.tanos.inami.data.scan.RawScanItem
import com.tanos.inami.data.work.ServerLibrarySyncScheduler
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistSongEntity
import com.tanos.inami.model.MusicServer
import com.tanos.inami.model.ServerLibraryMode
import com.tanos.inami.model.ServerPage
import com.tanos.inami.model.ServerSong
import com.tanos.inami.model.StreamSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tanos.inami.data.impl.FavoritesRepositoryImpl
import com.tanos.inami.data.impl.SongLinksImpl
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ServerLibraryRepositoryTest {
    private val app = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(app, InamiDatabase::class.java).allowMainThreadQueries().build()
    private val songs = db.songDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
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
        mediaStoreScanner = mockk(relaxed = true),
        songLinks = links,
        phoneChange = mockk(relaxed = true),
        ioDispatcher = Dispatchers.IO,
    )
    private val listed = HashMap<String, List<ServerSong>>()
    private var failure: MusicServerFailure? = null
    private val signedIn = MutableStateFlow<List<MusicServer>?>(null)
    private val servers = mockk<MusicServerRepository> {
        every { servers } returns signedIn
        coEvery { songs(any(), any()) } answers {
            val all = listed[firstArg()].orEmpty()
            val offset = secondArg<Int>()
            if (offset > 0) failure?.let { throw MusicServerException(it) }
            val next = offset + PAGE
            ServerPage(all.drop(offset).take(PAGE), next.takeIf { it < all.size || failure != null })
        }
        coEvery { albums(any(), any(), any()) } returns ServerPage(emptyList(), null)
    }
    private val scheduler = mockk<ServerLibrarySyncScheduler>(relaxed = true)
    private val downloads = mockk<DownloadRepository>(relaxed = true) { coEvery { enqueueOnce(any()) } returns "download" }
    private var folder: String? = "content://tree"
    private val library = ServerLibraryRepositoryImpl(
        store = ServerLibraryStore(app),
        reader = ServerLibraryReader(servers, mockk<TaildriveRepository>(), mockk()),
        indexer = indexer,
        songDao = songs,
        servers = servers,
        taildrive = mockk(relaxed = true),
        settingsRepository = mockk(relaxed = true),
        downloads = downloads,
        downloadFolder = mockk<DownloadFolderAccess>(relaxed = true) { coEvery { usableFolder(any()) } answers { folder } },
        scheduler = scheduler,
        scope = scope,
        ioDispatcher = Dispatchers.IO,
    )

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    @Test
    fun `songs come in with their album and leave when they leave the server`() = runBlocking {
        listed[A] = listOf(song(A, 1), song(A, 2), song(A, 3))
        switchOn(A)
        assertEquals(setOf("Song 1", "Song 2", "Song 3"), titles())
        val row = songs.getById(id(A, 1))!!
        assertNotNull(row.albumId)
        assertNotNull(row.artistId)
        assertEquals(1, row.trackNumber)

        listed[A] = listOf(song(A, 2).copy(coverUri = "inami-server://a/cover/new"), song(A, 3))
        library.syncNow(A)
        awaitRequested(A)
        assertTrue(library.runDue())
        assertEquals(setOf("Song 2", "Song 3"), titles())
        assertEquals("inami-server://a/cover/new", songs.getById(id(A, 2))!!.artworkUri)
        assertEquals(2, library.observe(A).first().songCount)
    }

    @Test
    fun `a list that breaks off or comes back empty takes nothing out`() = runBlocking {
        listed[A] = (1..5).map { song(A, it) }
        switchOn(A)

        failure = MusicServerFailure.UNREACHABLE
        library.syncNow(A)
        awaitRequested(A)
        assertFalse(library.runDue())
        assertEquals(5, titles().size)
        assertEquals(MusicServerFailure.UNREACHABLE.message, library.observe(A).first().failure)

        failure = null
        listed[A] = emptyList()
        library.syncNow(A)
        awaitRequested(A)
        assertFalse(library.runDue())
        assertEquals(5, titles().size)
    }

    @Test
    fun `songs on this device or another server aren't shown twice`() = runBlocking {
        indexer.index(listOf(file(1)))
        listed[A] = listOf(song(A, 1), song(A, 2))
        listed[A] = listed.getValue(A) + song(A, 4).copy(artist = "M|O|O|N")
        listed[B] = listOf(song(B, 2), song(B, 3), song(B, 4).copy(artist = "M, O, O, N"))
        switchOn(A)
        switchOn(B)
        assertEquals(setOf(1L, id(A, 2), id(A, 4), id(B, 3)), ids())

        library.setMode(A, ServerLibraryMode.OFF)
        awaitRequested(B)
        assertTrue(library.runDue())
        assertEquals("the other server steps in", setOf(1L, id(B, 2), id(B, 3), id(B, 4)), ids())
    }

    @Test
    fun `switching off leaves the songs in playlists and everything that isn't the server's`() = runBlocking {
        val favourite = RawScanItem(
            id = LibraryStreams.idOf("x|y"), displayName = "Y", title = "Y", artist = "X", album = "Y", durationMs = 1, trackNumber = 0, year = 0,
            sourceUri = LibraryStreams.uriOf(StreamSource.NEWPIPE, "https://youtu.be/x"), artworkUri = null, dateModifiedSec = 0, sizeBytes = 0,
        )
        indexer.index(listOf(file(9)))
        indexer.indexStreams(listOf(favourite))
        listed[A] = listOf(song(A, 1), song(A, 2))
        switchOn(A)
        assertEquals("the Last.fm import sees only its own rows", listOf(favourite.id), indexer.streamRows().map { it.id })
        val playlist = db.playlistDao().insertPlaylist(PlaylistEntity(name = "Mix", createdAtSec = 1))
        db.playlistDao().insertMembers(listOf(PlaylistSongEntity(playlist, id(A, 2), 0)))

        library.setMode(A, ServerLibraryMode.OFF)
        withTimeout(WAIT_MS) { library.observeAll().first { it.isEmpty() } }
        assertEquals(setOf(9L, favourite.id, id(A, 2)), ids())
    }

    @Test
    fun `an update whose worker is replaced halfway is done by the next one`() = runBlocking {
        listed[A] = (1..3).map { song(A, it) }
        val reading = CompletableDeferred<Unit>()
        coEvery { servers.songs(A, 0) } coAnswers {
            reading.complete(Unit)
            awaitCancellation()
        }
        library.setMode(A, ServerLibraryMode.STREAM)
        awaitRequested(A)
        val worker = launch(Dispatchers.IO) { library.runDue() }
        withTimeout(WAIT_MS) { reading.await() }
        worker.cancelAndJoin()

        coEvery { servers.songs(A, 0) } returns ServerPage(listed.getValue(A), null)
        assertTrue(library.runDue())
        assertEquals(3, titles().size)
    }

    @Test
    fun `a removed server's songs in playlists are marked until it is back`() = runBlocking {
        val server = mockk<MusicServer> { every { id } returns A }
        signedIn.value = listOf(server)
        library.start()
        listed[A] = listOf(song(A, 1), song(A, 2))
        switchOn(A)
        val playlist = db.playlistDao().insertPlaylist(PlaylistEntity(name = "Mix", createdAtSec = 1))
        db.playlistDao().insertMembers(listOf(PlaylistSongEntity(playlist, id(A, 2), 0)))
        val marked = db.playlistDao().observeUnavailablePlaylistSongIds(playlist)

        signedIn.value = emptyList()
        withTimeout(WAIT_MS) { marked.first { it == listOf(id(A, 2)) } }
        withTimeout(WAIT_MS) { library.observeAll().first { it.isEmpty() } }
        songs.markAllAvailable()
        assertEquals(listOf(id(A, 2)), marked.first())

        signedIn.value = listOf(server)
        withTimeout(WAIT_MS) { marked.first { it.isEmpty() } }
        assertEquals(setOf(id(A, 2)), ids())
    }

    @Test
    fun `a song in the recycling bin stays there`() = runBlocking {
        listed[A] = listOf(song(A, 1), song(A, 2))
        switchOn(A)
        songs.recycle(listOf(id(A, 1)), deletedAtSec = 5)
        library.syncNow(A)
        awaitRequested(A)
        library.runDue()
        assertEquals(setOf(id(A, 2)), ids())
    }

    @Test
    fun `download saves everything in one job and says when a folder is missing`() = runBlocking {
        listed[A] = listOf(song(A, 1))
        folder = null
        switchOn(A, ServerLibraryMode.DOWNLOAD)
        assertTrue(library.observe(A).first().needsDownloadFolder)
        coVerify(exactly = 0) { downloads.enqueueOnce(any()) }

        folder = "content://tree"
        library.syncNow(A)
        awaitRequested(A)
        library.runDue()
        assertFalse(library.observe(A).first().needsDownloadFolder)
        coVerify(exactly = 1) { downloads.enqueueOnce(match { it.track.sourceUrl == MusicServerUris.library(A) }) }

        library.setMode(A, ServerLibraryMode.STREAM)
        coVerify(timeout = WAIT_MS) { downloads.cancel("download") }
    }

    private suspend fun switchOn(server: String, mode: ServerLibraryMode = ServerLibraryMode.STREAM) {
        library.setMode(server, mode)
        awaitRequested(server)
        verify(atLeast = 1, timeout = WAIT_MS) { scheduler.request(any()) }
        assertTrue(library.runDue())
    }

    private suspend fun awaitRequested(server: String) = withTimeout(WAIT_MS) { library.observe(server).first { it.waiting } }

    private suspend fun titles() = songs.getAllActive().map { it.title }.toSet()

    private suspend fun ids() = songs.getAllActive().map { it.id }.toSet()

    private fun id(server: String, n: Int) = LibraryStreams.ownIdOf(MusicServerUris.song(server, "$n"))

    private fun song(server: String, n: Int) = ServerSong(
        id = "$n", uri = MusicServerUris.song(server, "$n"), title = "Song $n", artist = "Artist", album = "Album", trackNumber = n, durationMs = 200_000L + n,
    )

    private fun file(n: Int) = RawScanItem(
        id = n.toLong(), displayName = "$n.mp3", title = "Song $n", artist = "Artist", album = "Album", durationMs = 200_000, trackNumber = n, year = 0,
        sourceUri = "content://media/external/audio/media/$n", artworkUri = null, dateModifiedSec = 1, sizeBytes = 1,
    )

    private companion object {
        const val A = "a"
        const val B = "b"
        const val PAGE = 2
        const val WAIT_MS = 5_000L
    }
}
