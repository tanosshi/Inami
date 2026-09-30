package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.RemotePlaybackUnavailableException
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.RemoteUris
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createTestRemoteCacheDatabase
import com.tanos.inami.remote.protocol.RemoteArtistRef
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteLookupIdentity
import com.tanos.inami.remote.protocol.RemoteSongDto
import com.tanos.inami.remote.transport.FakeRemoteHost
import com.tanos.inami.remote.transport.FakeRemoteTransport
import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class PlayHereSourcesTest {
    private val directory = Files.createTempDirectory("inami-play-here-sources-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val cache = RoomRemoteCacheStore(database.remoteDao())
    private val host = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 3, songCount = 3))
    private val context = RemoteBackendContext("phone", FakeRemoteTransport(host), cache, MutableStateFlow(RemoteCapabilities()))

    @After fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    private fun track(title: String, artist: String, durationMs: Long? = 200_000, album: String? = null) =
        SongMatcher.Track(title, listOf(artist), album, durationMs)

    @Test fun theMatcherIgnoresCaseAccentsWidthAndDecorationsButNotOtherVersions() {
        val wanted = track("Café del Mar", "Energy 52", 452_000)
        assertTrue(SongMatcher.score(wanted, track("CAFE DEL MAR", "energy 52", 452_500)) >= SongMatcher.SAME_SONG)
        assertTrue(SongMatcher.score(wanted, track("ＣＡＦＥ ＤＥＬ ＭＡＲ", "Energy 52", 453_000)) >= SongMatcher.SAME_SONG)
        assertTrue(SongMatcher.score(track("Don't Stop Me Now", "Queen"),
            track("Dont Stop Me Now (2011 Remaster)", "Queen feat. Nobody", 201_000)) >= SongMatcher.SAME_SONG)
        assertTrue(SongMatcher.score(track("夜に駆ける", "YOASOBI", 261_000), track("夜に駆ける", "YOASOBI", 262_000)) >= SongMatcher.SAME_SONG)
        assertTrue(SongMatcher.score(track("Blue Monday", "New Order"), track("Blue Monday (Live)", "New Order")) < SongMatcher.LIKELY)
        assertTrue(SongMatcher.score(track("Blue Monday", "New Order", 449_000), track("Blue Monday", "New Order", 300_000)) < SongMatcher.SAME_SONG)
        assertTrue(SongMatcher.score(track("Blue Monday", "New Order"), track("True Faith", "New Order")) < SongMatcher.LIKELY)
    }

    private fun localMusic(vararg songs: Song): MusicRepository =
        Proxy.newProxyInstance(MusicRepository::class.java.classLoader, arrayOf(MusicRepository::class.java)) { _, method, _ ->
            when (method.name) {
                "search" -> flowOf(songs.toList())
                "hashCode" -> 0
                else -> null
            }
        } as MusicRepository

    private fun remoteSpec() = MediaItemSpec("9", RemoteUris.song("phone", "h1"), "Blue Monday", "New Order", source = SongSource.REMOTE)

    @Test fun thisDevicesCopyPlaysItsOwnFileAndNeverGuessesWithoutDetails() = runBlocking<Unit> {
        cache.putSongs("phone", listOf(RemoteSongDto("h1", durationMs = 449_000,
            lookupIdentity = RemoteLookupIdentity("h1", "Blue Monday", listOf("New Order"), durationMs = 449_000))))
        val mine = Song(77, "Blue Monday", "New Order", "Power", 448_500, sourceUri = "file:///C:/Music/blue.flac", mimeType = "audio/flac")
        val other = Song(78, "Blue Monday (Live)", "New Order", "Live", 449_000, sourceUri = "file:///C:/Music/live.flac")
        val provider = ThisDeviceCopyProvider(context, localMusic(other, mine))
        val resolved = provider.open(remoteSpec(), "h1")!!
        assertEquals("file:///C:/Music/blue.flac", resolved.uri)
        assertEquals("9", resolved.id)
        assertNull(ThisDeviceCopyProvider(context, localMusic(other)).open(remoteSpec(), "h1"))

        // A song the other device shares nothing about is never matched by guesswork.
        cache.putSongs("phone", listOf(RemoteSongDto("h2", durationMs = 1_000)))
        assertNull(provider.open(remoteSpec(), "h2"))
    }

    @Test fun onlineMatchesPlayOnlyWhenConfidentAndOtherwiseOfferTheCandidates() = runBlocking<Unit> {
        cache.putSongs("phone", listOf(RemoteSongDto("h1", title = "Blue Monday", artists = listOf(RemoteArtistRef("a", "New Order")),
            durationMs = 449_000)))
        fun remote(title: String, duration: Long) = RemoteTrack(title, "https://example.invalid/$title", title, "New Order",
            durationMs = duration, backend = StreamSource.NEWPIPE)
        val resolved = mutableListOf<String>()
        fun provider(vararg tracks: RemoteTrack) = OnlineProvider(context, { _, _ -> tracks.toList() },
            { track -> resolved += track.title; MediaItemSpec("x", "https://stream.invalid/${track.title}", track.title, "", source = SongSource.STREAM) },
            { "Galaxy" })

        val spec = provider(remote("Blue Monday (Live)", 460_000), remote("Blue Monday", 449_500)).open(remoteSpec(), "h1")!!
        assertEquals(listOf("Blue Monday"), resolved)
        assertEquals("9", spec.id)
        assertEquals("Blue Monday", spec.title)

        val weak = runCatching { provider(remote("Blue Monday (Live)", 600_000)).open(remoteSpec(), "h1") }.exceptionOrNull()
        assertTrue(weak is LowConfidenceMatchException)
        assertEquals(1, (weak as LowConfidenceMatchException).candidates.size)

        cache.putSongs("phone", listOf(RemoteSongDto("h3", durationMs = 1_000)))
        val hidden = runCatching { provider(remote("Blue Monday", 449_000)).open(remoteSpec(), "h3") }.exceptionOrNull()
        assertTrue(hidden is RemotePlaybackUnavailableException)
        assertEquals("Online playback unavailable · Galaxy isn't sharing song details for online matching", hidden?.message)
    }
}
