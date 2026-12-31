package com.tanos.inami.playback.session

import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.Song
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@UnstableApi
@RunWith(RobolectricTestRunner::class)
class CarLibraryTest {
    private var tracks = emptyList<Song>()
    private val music = mockk<MusicRepository> { coEvery { getPlayableSongs(any()) } answers { tracks } }
    private val playlists = mockk<PlaylistRepository>(relaxed = true) { every { observePlaylistTracks(1) } answers { flowOf(tracks) } }
    private val library = CarLibrary(ApplicationProvider.getApplicationContext(), music, playlists, mockk())
    private val playlist = CarNode.PlaylistSongs(1)

    private fun songs(count: Int) = List(count) { Song(it + 1L, "Song ${it + 1}", "Artist", "Album", 1_000, sourceUri = "content://$it") }

    @Test
    fun `a long playlist opens in parts and still plays as a whole`() = runTest {
        tracks = songs(450)

        val parts = library.children(playlist)
        assertEquals(listOf("1 – 200", "201 – 400", "401 – 450"), parts.map { it.mediaMetadata.title.toString() })

        val shown = parts.flatMap { library.children(CarNode.parse(it.mediaId)!!) }
        assertEquals(tracks.map(Song::title), shown.map { it.mediaMetadata.title.toString() })

        val (queue, index) = library.queueFor(shown[420].mediaId)!!
        assertEquals(450, queue.size)
        assertEquals(420, index)
    }

    @Test
    fun `a short playlist opens at once`() = runTest {
        tracks = songs(400)
        assertEquals(400, library.children(playlist).size)
    }
}
