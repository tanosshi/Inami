package com.tanos.inami.playback.session

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CarNodeTest {
    private val nodes = listOf(
        CarNode.Root, CarNode.Home, CarNode.Playlists, CarNode.Albums, CarNode.Artists, CarNode.AllSongs, CarNode.Recent,
        CarNode.Added, CarNode.Top, CarNode.SongsFrom('#'), CarNode.SongsFrom('Я'), CarNode.PlaylistSongs(-4), CarNode.AlbumSongs(12),
        CarNode.ArtistSongs(7), CarNode.Search("AC/DC #1 50%"),
        CarNode.AlbumsFrom('A'), CarNode.ArtistsFrom('#'), CarNode.Part(CarNode.Playlists, 400), CarNode.Part(CarNode.PlaylistSongs(-4), 200),
        CarNode.Part(CarNode.SongsFrom('S'), 0),
    )

    @Test
    fun `every place survives the trip to the car and back`() {
        nodes.forEach { assertEquals(it, CarNode.parse(it.address)) }
        assertEquals(nodes.size, nodes.map(CarNode::address).distinct().size)
    }

    @Test
    fun `a song remembers the list it was tapped in`() {
        nodes.forEach { assertEquals(it to -99L, CarNode.parseSong(it.songAddress(-99))) }
        nodes.forEach { assertNull(CarNode.parseSong(it.address)) }
    }

    @Test
    fun `other addresses are not places`() {
        listOf("", "car", "car/none", "car/album/x", "12", "album/3", "car/album/", "car/part/5", "car/part/x/car/playlist/1", "car/part/-1/car/playlist/1", "car/part/0/car/part/0/car/albums").forEach { assertNull(it, CarNode.parse(it)) }
    }

    @Test
    fun `covers are only reachable by the name they were given`() {
        val source = "file:///data/user/0/app/files/cover.jpg"
        val name = CarCovers.nameOf(source)
        assertEquals(name, CarCovers.nameOf(source))
        assertEquals(Uri.parse(source), CarCovers.sourceOf(name))
        assertNotEquals(name, CarCovers.nameOf("$source.other"))
        assertNull(CarCovers.sourceOf(source))
        assertNull(CarCovers.sourceOf("cover.jpg"))
    }
}
