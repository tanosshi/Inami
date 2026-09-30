package com.tanos.inami.remote.cache

import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.RemoteMusicRepository
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteLookupIdentity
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

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteLookupIdentityCacheTest {
    private val directory = Files.createTempDirectory("inami-remote-lookup-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val cache = RoomRemoteCacheStore(database.remoteDao())

    @After fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    @Test fun matchKeysIgnoreCaseAccentsPunctuationAndVersionTags() {
        assertEquals("dont stop me now|queen", RemoteMatchKey.of("Don't Stop Me Now (2011 Remaster)", "QUEEN"))
        assertEquals("cafe del mar|energy 52", RemoteMatchKey.of("Café  del Mar [Radio Edit]", "Energy-52"))
        assertEquals("title|", RemoteMatchKey.of("Title", null))
        assertNull(RemoteMatchKey.of("  ", "Artist"))
        assertNull(RemoteMatchKey.of(null, "Artist"))
    }

    @Test fun aSongSharedOnlyByLookupIdentityIsNamedSortedAndMatchable() = runBlocking<Unit> {
        val identityOnly = RemoteSongDto("s1", durationMs = 200_000,
            lookupIdentity = RemoteLookupIdentity("s1", "Blue Monday", listOf("New Order"), "Power, Corruption & Lies", 449_000))
        val nothing = RemoteSongDto("s2", durationMs = 1_000)
        cache.putSongs("phone", listOf(identityOnly, nothing))

        val row = cache.dao.song("phone", "s1")!!
        assertEquals("blue monday", row.title)
        assertEquals("new order", row.artist)
        assertEquals("blue monday|new order", row.matchKey)
        assertEquals(449_000L, row.lookupDurationMs)
        assertNull(cache.dao.song("phone", "s2")!!.matchKey)

        val host = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 1, songCount = 3))
        val context = RemoteBackendContext("phone", FakeRemoteTransport(host), cache, MutableStateFlow(RemoteCapabilities()))
        val songs = RemoteMusicRepository(context).observeSongs(listOf(row.cacheId, cache.dao.song("phone", "s2")!!.cacheId))
        val mapped = songs.first()
        assertEquals("Blue Monday", mapped[0].title)
        assertEquals("New Order", mapped[0].artist)
        assertEquals("Power, Corruption & Lies", mapped[0].album)
        // Nothing shared means neutral labels, never invented values.
        assertEquals("Unknown title", mapped[1].title)
        assertEquals("", mapped[1].album)
    }
}
