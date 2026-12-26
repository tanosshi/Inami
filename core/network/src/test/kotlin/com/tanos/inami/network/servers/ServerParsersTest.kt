package com.tanos.inami.network.servers

import com.tanos.inami.common.MusicServerUris
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerParsersTest {
    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `a Subsonic song keeps its numbers, cover and file type`() {
        val song = SubsonicParser("srv").song(
            json(
                """{"id":"a/1","title":"Song","artist":"A","displayArtist":"A & B","album":"Al","track":3,"discNumber":2,
                "duration":215,"coverArt":"mf-1","suffix":"FLAC","size":31457280,"isDir":false,
                "genre":"Rock","year":1999,"bitRate":900,"samplingRate":44100,"contentType":"audio/flac"}""",
            ),
        )!!
        assertEquals("A & B", song.artist)
        assertEquals(215_000L, song.durationMs)
        assertEquals("flac", song.fileExtension)
        assertEquals(3 to 2, song.trackNumber to song.discNumber)
        assertEquals("Rock" to 1999, song.genre to song.year)
        assertEquals(900_000 to 44_100, song.bitrate to song.sampleRate)
        assertEquals("a/1", MusicServerUris.parse(song.uri)!!.id)
        assertEquals("mf-1", MusicServerUris.parse(song.coverUri)!!.id)
    }

    @Test
    fun `Subsonic folders, videos and entries without a name are left out`() {
        val parser = SubsonicParser("srv")
        assertNull(parser.song(json("""{"id":"1","title":"Folder","isDir":true}""")))
        assertNull(parser.song(json("""{"id":"1","title":"Clip","type":"video"}""")))
        assertNull(parser.song(json("""{"id":"1"}""")))
        assertEquals("track.mp3", parser.song(json("""{"id":"1","path":"x/track.mp3"}"""))!!.title)
        assertNull(parser.album(json("""{"name":"No id"}""")))
    }

    @Test
    fun `a Jellyfin song uses the album cover and the ending of its file`() {
        val song = JellyfinParser("srv").song(
            json(
                """{"Id":"9","Type":"Audio","Name":"Song","Artists":["A","B"],"AlbumArtist":"A","Album":"Al","AlbumId":"77",
                "AlbumPrimaryImageTag":"t","RunTimeTicks":2150000000,"IndexNumber":4,"ImageTags":{},"Genres":["Rock","Pop"],"ProductionYear":2001,
                "MediaSources":[{"Path":"/music/a.b/song.m4a","Container":"mov,mp4,m4a","Size":100}]}""",
            ),
        )!!
        assertEquals("A, B", song.artist)
        assertEquals("Rock;Pop" to 2001, song.genre to song.year)
        assertEquals(215_000L, song.durationMs)
        assertEquals("m4a", song.fileExtension)
        assertEquals("77", MusicServerUris.parse(song.coverUri)!!.id)
    }

    @Test
    fun `Jellyfin video playlists and items are left out`() {
        val parser = JellyfinParser("srv")
        assertNull(parser.song(json("""{"Id":"1","Type":"Movie","Name":"M"}""")))
        assertNull(parser.playlist(json("""{"Id":"1","Name":"P","MediaType":"Video"}""")))
        assertNull(parser.album(json("""{"Id":"1","Name":"P"}"""))!!.coverUri)
    }

    @Test
    fun `a folder of loose songs doesn't become an album of every artist in it`() {
        fun song(id: String, album: String, artist: String) = Json.parseToJsonElement(
            """{"Id":"$id","Name":"$id","Type":"Audio","Album":"$album","AlbumId":"folder","AlbumArtist":"$artist",
                "AlbumArtists":[{"Name":"$artist","Id":"$artist"}],"ImageTags":{"Primary":"x"},"ProductionYear":200$id}""",
        ).jsonObject
        val songs = listOf(song("1", "Monkey Business", "peas"), song("2", "", "peas"), song("3", "Boy", "peas"), song("4", "Brokendate", "truise"))

        val albums = JellyfinParser("srv").albumsOf("peas", songs)

        assertEquals(listOf("Boy", "Monkey Business"), albums.map { it.name })
        assertEquals(listOf("folder/Boy", "folder/Monkey Business"), albums.map { it.id })
        assertEquals("3", MusicServerUris.parse(albums.first().coverUri)!!.id)
    }
}
