package com.tanos.inami.remote.cache

import com.tanos.inami.model.SortOrder
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.RemoteMusicRepository
import com.tanos.inami.remote.protocol.RemoteAlbumDto
import com.tanos.inami.remote.protocol.RemoteArtistDto
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteGenreDto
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

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteCatalogOrderTest {
    private val directory = Files.createTempDirectory("inami-remote-order-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val cache = RoomRemoteCacheStore(database.remoteDao())
    private val host = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 1, songCount = 3))
    private val music = RemoteMusicRepository(RemoteBackendContext("phone", FakeRemoteTransport(host), cache,
        MutableStateFlow(RemoteCapabilities(libraryBrowsing = true))))

    @After fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    @Test fun moreThanTenThousandAlbumsAreListedInSqlOrder() = runBlocking<Unit> {
        val random = java.util.Random(7)
        val albums = (1..10_500).map { index ->
            RemoteAlbumDto("a$index", title = "Album %05d %05d".format(random.nextInt(100_000), index),
                albumArtist = "Artist %03d".format(index % 700), year = 1960 + index % 60, dateAddedMs = index * 10L)
        }
        albums.chunked(500).forEach { cache.putAlbums("phone", it) }

        val byTitle = music.observeAlbums(SortOrder.TITLE_ASC).first()
        assertEquals(10_500, byTitle.size)
        assertEquals(byTitle.map { it.name.lowercase() }.sorted(), byTitle.map { it.name.lowercase() })

        val byArtist = music.observeAlbums(SortOrder.ARTIST_ASC).first()
        assertEquals(byArtist.map { it.artistName.lowercase() }.sorted(), byArtist.map { it.artistName.lowercase() })

        val newest = music.observeRecentlyAddedAlbums(3).first()
        assertEquals(listOf("a10500", "a10499", "a10498").map { id -> albums.single { it.id == id }.title },
            newest.map { it.name })
    }

    @Test fun artistsAndGenresSortByNameAndSongCount() = runBlocking<Unit> {
        cache.putArtists("phone", listOf(
            RemoteArtistDto("r1", name = "beta", songCount = 3),
            RemoteArtistDto("r2", name = "Alpha", songCount = 9),
            RemoteArtistDto("r3", name = "gamma", songCount = 1),
        ))
        cache.putGenres("phone", listOf(RemoteGenreDto("g1", name = "Rock"), RemoteGenreDto("g2", name = "ambient")))
        assertEquals(listOf("Alpha", "beta", "gamma"), music.observeArtists(SortOrder.TITLE_ASC).first().map { it.name })
        assertEquals(listOf("gamma", "beta", "Alpha"), music.observeArtists(SortOrder.TITLE_DESC).first().map { it.name })
        assertEquals(listOf("Alpha", "beta"), music.observeMostPopulatedArtists(2).first().map { it.name })
        assertEquals(listOf("ambient", "Rock"), music.observeGenres().first().map { it.name })
    }
}
