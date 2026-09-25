package com.tanos.inami.app

import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.RemoteMusicRepository
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createDesktopRemoteCacheDatabase
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteSongDto
import com.tanos.inami.remote.transport.FakeRemoteHost
import com.tanos.inami.remote.transport.FakeRemoteTransport
import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import java.nio.file.Files
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class HomeLibraryTest {
    private val directory = Files.createTempDirectory("inami-home-")
    private val database = createDesktopRemoteCacheDatabase(directory)
    private val cache = RoomRemoteCacheStore(database.remoteDao())

    @After fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    @Test fun homeFindsTheNewestSongsInALibraryLargerThanTheOldListCap() = runBlocking<Unit> {
        // Titles sort the newest songs last, so a capped title-ordered list would never contain them.
        val songs = (1..2_500).map { RemoteSongDto("s$it", title = "Song ${10_000 - it}", durationMs = 1_000, dateAddedMs = it * 1_000L) }
        songs.chunked(500).forEach { cache.putSongs("phone", it) }
        val host = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 1, songCount = 3))
        val transport = FakeRemoteTransport(host)
        transport.connect(com.tanos.inami.remote.session.RemoteTarget("192.168.1.2", 3001), host.issueCredential())
        val music = RemoteMusicRepository(RemoteBackendContext("phone", transport, cache,
            MutableStateFlow(RemoteCapabilities(libraryBrowsing = true))))

        val home = homeLibrary(music, topSongIds = emptyList(), favoriteSongIds = emptySet()).first()
        assertEquals(2_500, home.songCount)
        assertEquals((2_500 downTo 2_493).map { "Song ${10_000 - it}" }, home.recentSongs.map { it.title })
        assertEquals(home.recentSongs.take(HomeLibrary.SUGGESTIONS).map { it.id }, home.suggestions.map { it.id }.take(8))
    }

    @Test fun anEmptyRemoteLibraryIsReportedAsEmptyNotLoading() = runBlocking<Unit> {
        val host = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 1, songCount = 3))
        val transport = FakeRemoteTransport(host)
        transport.connect(com.tanos.inami.remote.session.RemoteTarget("192.168.1.2", 3001), host.issueCredential())
        val music = RemoteMusicRepository(RemoteBackendContext("phone", transport, cache,
            MutableStateFlow(RemoteCapabilities(libraryBrowsing = true))))
        assertEquals(0, homeLibrary(music, emptyList(), emptySet()).first().songCount)
        assertNull(HomeLibrary.Loading.songCount)
    }
}
