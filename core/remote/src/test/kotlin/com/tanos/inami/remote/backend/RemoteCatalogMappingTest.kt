package com.tanos.inami.remote.backend

import com.tanos.inami.remote.cache.RemoteCachedRow
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createTestRemoteCacheDatabase
import com.tanos.inami.remote.protocol.RemoteAlbumDto
import com.tanos.inami.remote.protocol.RemoteArtistDto
import com.tanos.inami.remote.protocol.RemoteArtistRef
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.protocol.RemoteProtocol
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.sync.RemoteSyncCoordinator
import com.tanos.inami.remote.transport.FakeRemoteHost
import com.tanos.inami.remote.transport.FakeRemoteTransport
import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import com.tanos.inami.remote.transport.RemoteResult
import java.nio.file.Files
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** G21: another device's albums and artists as this device's screens show them. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteCatalogMappingTest {
    private val mapper = RemoteDomainMapper("phone")
    private val directory = Files.createTempDirectory("inami-remote-catalog-")
    private val database = createTestRemoteCacheDatabase(directory)

    @After
    fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    @Test fun albumsLinkTheirArtistAndPreferTheAlbumArtist() {
        val dto = RemoteAlbumDto("al1", title = "Moon Safari", albumArtist = "Air",
            artists = listOf(RemoteArtistRef("ar1", "Nicolas Godin"), RemoteArtistRef("ar2", "JB Dunckel")),
            year = 1998, songCount = 10, artwork = RemoteArtworkRef("album", "al1", "r1"))
        val album = mapper.album(7, dto, mapOf("ar1" to 42L))
        assertEquals(7L, album.id)
        assertEquals("Moon Safari", album.name)
        assertEquals("Air", album.artistName)
        assertEquals(42L, album.artistId)
        assertEquals(1998, album.year)
        assertEquals(10, album.trackCount)
        assertEquals(RemoteUris.artwork("phone", dto.artwork!!), album.artworkUri)

        // Without an album artist the credited artists are listed; an artist not cached yet links to nothing.
        val credited = mapper.album(8, dto.copy(albumArtist = null), emptyMap())
        assertEquals("Nicolas Godin, JB Dunckel", credited.artistName)
        assertNull(credited.artistId)
    }

    @Test fun withheldNamesFallBackToNeutralLabels() {
        val album = mapper.album(1, RemoteAlbumDto("al1"), emptyMap())
        assertEquals(RemoteDomainMapper.UNKNOWN_ALBUM, album.name)
        assertEquals("", album.artistName)
        assertNull(album.artworkUri)

        val artist = mapper.artist(row(3, RemoteProtocol.json.encodeToString(RemoteArtistDto.serializer(), RemoteArtistDto("ar1"))))!!
        assertEquals(RemoteDomainMapper.UNKNOWN_ARTIST, artist.name)
        assertNull(artist.imageUri)
        // A damaged row is skipped instead of shown with made-up values.
        assertNull(mapper.artist(row(4, "{not json")))
    }

    @Test fun artistsCarryTheirCountsAndPicture() {
        val dto = RemoteArtistDto("ar1", name = "Air", albumCount = 3, songCount = 31, artwork = RemoteArtworkRef("artist", "ar1", "r2"))
        val artist = mapper.artist(row(5, RemoteProtocol.json.encodeToString(RemoteArtistDto.serializer(), dto)))!!
        assertEquals(5L, artist.id)
        assertEquals("Air", artist.name)
        assertEquals(3, artist.albumCount)
        assertEquals(31, artist.trackCount)
        assertEquals(RemoteUris.artwork("phone", dto.artwork!!), artist.imageUri)
    }

    @Test fun syncedAlbumsAndArtistsMatchTheOtherDevicesCatalog() = runBlocking<Unit> {
        val library = RemoteFixtureLibrary.generate(seed = 13, songCount = 120)
        val host = FakeRemoteHost(library)
        val transport = FakeRemoteTransport(host)
        val cache = RoomRemoteCacheStore(database.remoteDao())
        val bootstrap = (transport.connect(RemoteTarget("192.168.1.82", 3001), host.issueCredential()) as RemoteResult.Success).value
        assertTrue(RemoteSyncCoordinator(host.device.id, transport, cache, clock = { 1L }).synchronize(bootstrap) is RemoteResult.Success)
        val music = RemoteMusicRepository(RemoteBackendContext(host.device.id, transport, cache, MutableStateFlow(bootstrap.capabilities)))

        val artists = music.observeArtists().first()
        assertEquals(library.artists.mapNotNull { it.name }.sorted(), artists.map { it.name }.sorted())
        val artistByName = artists.associateBy { it.name }
        val albums = music.observeAlbums().first()
        assertEquals(library.albums.size, albums.size)
        for (dto in library.albums) {
            val album = albums.single { it.name == (dto.title ?: RemoteDomainMapper.UNKNOWN_ALBUM) && it.year == dto.year &&
                it.trackCount == dto.songCount }
            // Each album opens its artist's page on this device.
            val first = dto.artists.firstOrNull()?.name
            if (first != null) assertEquals(artistByName.getValue(first).id, album.artistId)
        }
        // An album's own list holds exactly the other device's songs on that album.
        val sampleDto = library.albums.first { dto -> library.songs.any { it.album?.id == dto.id } }
        val sample = albums.single { it.name == sampleDto.title && it.year == sampleDto.year }
        assertEquals(library.songs.filter { it.album?.id == sampleDto.id }.map { it.title }.sortedBy { it },
            music.observeAlbumTracks(sample.id).first().map { it.title }.sortedBy { it })
    }

    private fun row(cacheId: Long, payload: String) = RemoteCachedRow(cacheId, "r$cacheId", payload)
}
