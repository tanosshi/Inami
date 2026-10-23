package com.tanos.inami.data.migration

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForeignPlaylistParserTest {

    @Test
    fun `m3u keeps extinf names, paths and the playlist title`() {
        val result = parse(
            "Road trip.m3u8",
            """
            #EXTM3U
            #PLAYLIST:Summer
            #EXTINF:215,Daft Punk - One More Time
            /storage/emulated/0/Music/Daft Punk/01 One More Time.flac
            ../Music/untitled.mp3
            """.trimIndent(),
        )
        assertEquals(ForeignFormat.M3U, result.format)
        val playlist = result.playlists.single()
        assertEquals("Summer", playlist.name)
        assertEquals(ForeignTrack("One More Time", "Daft Punk", location = "/storage/emulated/0/Music/Daft Punk/01 One More Time.flac"), playlist.tracks[0])
        assertEquals("../Music/untitled.mp3", playlist.tracks[1].location)
    }

    @Test
    fun `pls pairs files with titles by index`() {
        val result = parse(
            "mix.pls",
            "[playlist]\nFile2=b.mp3\nTitle2=Artist B - Song B\nFile1=a.mp3\nNumberOfEntries=2\nVersion=2\n",
        )
        val tracks = result.playlists.single().tracks
        assertEquals(listOf("a.mp3", "b.mp3"), tracks.map { it.location })
        assertEquals("Artist B", tracks[1].artist)
    }

    @Test
    fun `xspf reads title, creator, album and location`() {
        val result = parse(
            "vlc.xspf",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <playlist xmlns="http://xspf.org/ns/0/" version="1">
              <title>Evening</title>
              <trackList>
                <track><location>file:///music/a.ogg</location><title>Song A</title><creator>Band</creator><album>LP</album></track>
              </trackList>
            </playlist>
            """.trimIndent(),
        )
        assertEquals(ForeignFormat.XSPF, result.format)
        assertEquals("Evening", result.playlists.single().name)
        assertEquals(ForeignTrack("Song A", "Band", "LP", "file:///music/a.ogg"), result.playlists.single().tracks.single())
    }

    @Test
    fun `itunes library keeps user playlists and skips built in ones`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple Computer//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0"><dict>
              <key>Tracks</key><dict>
                <key>10</key><dict><key>Track ID</key><integer>10</integer><key>Name</key><string>Halo</string><key>Artist</key><string>Beyoncé</string><key>Location</key><string>file://localhost/C:/Music/Halo.m4a</string></dict>
                <key>11</key><dict><key>Track ID</key><integer>11</integer><key>Name</key><string>Yellow</string><key>Artist</key><string>Coldplay</string></dict>
              </dict>
              <key>Playlists</key><array>
                <dict><key>Name</key><string>Library</string><key>Master</key><true/><key>Playlist Items</key><array><dict><key>Track ID</key><integer>10</integer></dict></array></dict>
                <dict><key>Name</key><string>Music</string><key>Distinguished Kind</key><integer>4</integer><key>Playlist Items</key><array><dict><key>Track ID</key><integer>10</integer></dict></array></dict>
                <dict><key>Name</key><string>Favourites</string><key>Playlist Items</key><array>
                  <dict><key>Track ID</key><integer>11</integer></dict><dict><key>Track ID</key><integer>10</integer></dict>
                </array></dict>
              </array>
            </dict></plist>
        """.trimIndent()
        val result = parse("Library.xml", xml)
        assertEquals(ForeignFormat.ITUNES_XML, result.format)
        val playlist = result.playlists.single()
        assertEquals("Favourites", playlist.name)
        assertEquals(listOf("Yellow", "Halo"), playlist.tracks.map { it.title })
        assertEquals("Beyoncé", playlist.tracks[1].artist)
    }

    @Test
    fun `exportify csv handles quoted commas and escaped quotes`() {
        val csv = "\"Track URI\",\"Track Name\",\"Artist Name(s)\",\"Album Name\"\n" +
            "\"spotify:track:1\",\"Hello, \"\"World\"\"\",\"Tyler, The Creator\",\"IGOR\"\n"
        val result = parse("liked.csv", csv)
        assertEquals(ForeignFormat.CSV, result.format)
        val track = result.playlists.single().tracks.single()
        assertEquals("Hello, \"World\"", track.title)
        assertEquals("Tyler, The Creator", track.artist)
        assertEquals("IGOR", track.album)
    }

    @Test
    fun `tunemymusic csv splits rows into their playlists`() {
        val csv = "Track name,Artist name,Album,Playlist name,Type,ISRC\n" +
            "A,X,,Gym,Playlist,\nB,Y,,Chill,Playlist,\nC,Z,,Gym,Playlist,\n"
        val result = parse("export.csv", csv)
        assertEquals(listOf("Gym", "Chill"), result.playlists.map { it.name })
        assertEquals(2, result.playlists.first().tracks.size)
    }

    @Test
    fun `old takeout playlist csv finds the header below the metadata rows`() {
        val csv = "Playlist Id,Channel Id,Time Created\nPLabc,UC1,2020-01-01\n\nVideo Id,Time Added\ndQw4w9WgXcQ,2020-01-02\n"
        val result = parse("Liked Music-videos.csv", csv)
        assertEquals(ForeignFormat.TAKEOUT, result.format)
        val playlist = result.playlists.single()
        assertEquals("Liked Music", playlist.name)
        assertEquals("dQw4w9WgXcQ", playlist.tracks.single().videoId)
    }

    @Test
    fun `takeout comments are not mistaken for a playlist`() {
        val csv = "Comment ID,Channel ID,Comment Create Timestamp,Price,Parent Comment ID,Post ID,Video ID,Comment Text\n" +
            "c1,UC1,2020,0,,,dQw4w9WgXcQ,nice\n"
        assertTrue(parse("comments.csv", csv).playlists.isEmpty())
    }

    @Test
    fun `spotify account data reads playlists, local files and liked songs`() {
        val json = """
            {"playlists":[{"name":"Run","items":[
              {"track":{"trackName":"Song","artistName":"Artist","albumName":"Album","trackUri":"spotify:track:1"},"episode":null},
              {"track":null,"episode":null,"localTrack":{"uri":"spotify:local:Local+Artist:Local+Album:Local+Song:200"}}
            ]}]}
        """.trimIndent()
        val result = parse("Playlist1.json", json)
        assertEquals(ForeignFormat.SPOTIFY_JSON, result.format)
        val tracks = result.playlists.single().tracks
        assertEquals(ForeignTrack("Song", "Artist", "Album"), tracks[0])
        assertEquals(ForeignTrack("Local Song", "Local Artist", "Local Album"), tracks[1])

        val liked = parse("YourLibrary.json", """{"tracks":[{"artist":"A","album":"B","track":"C","uri":"spotify:track:2"}]}""")
        assertEquals("Liked Songs", liked.playlists.single().name)
    }

    @Test
    fun `zip archives merge every playlist file inside`() {
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("Spotify Account Data/Playlist1.json"))
                zip.write("""{"playlists":[{"name":"One","items":[{"track":{"trackName":"S","artistName":"A"}}]}]}""".toByteArray())
                zip.putNextEntry(ZipEntry("Spotify Account Data/StreamingHistory0.json"))
                zip.write("""[{"endTime":"x"}]""".toByteArray())
                zip.putNextEntry(ZipEntry("other/road.m3u"))
                zip.write("#EXTM3U\na.mp3\n".toByteArray())
                zip.closeEntry()
            }
        }.toByteArray()
        val result = ForeignPlaylistParser.parse("my_spotify_data.zip", bytes)
        assertEquals(ForeignFormat.SPOTIFY_JSON, result.format)
        assertEquals(listOf("One", "road"), result.playlists.map { it.name })
    }

    @Test
    fun `utf16 apple music text export is read as a table`() {
        val text = "Name\tArtist\tComposer\tAlbum\tLocation\r\nSong\tArtist\t\tAlbum\tC:\\Music\\Song.m4a\r\n"
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        val result = ForeignPlaylistParser.parse("Playlist.txt", bytes)
        assertEquals(ForeignFormat.APPLE_TEXT, result.format)
        assertEquals(ForeignTrack("Song", "Artist", "Album", "C:\\Music\\Song.m4a"), result.playlists.single().tracks.single())
    }

    @Test
    fun `plain song lists split artist and title`() {
        val result = parse("songs.txt", "AC/DC - Thunderstruck\nIntro\n")
        assertEquals(ForeignFormat.TEXT, result.format)
        assertEquals(ForeignTrack("Thunderstruck", "AC/DC"), result.playlists.single().tracks[0])
        assertNull(result.playlists.single().tracks[1].artist)
    }

    @Test
    fun `m3u output keeps names matchable and never turns songs into comments`() {
        val m3u = ForeignPlaylist(
            "x",
            listOf(
                ForeignTrack("Thunderstruck", "AC/DC"),
                ForeignTrack("#1 Crush", "Garbage"),
                ForeignTrack(title = null, videoId = "dQw4w9WgXcQ"),
            ),
        ).toM3u().lines()
        assertEquals("#EXTINF:-1,AC/DC - Thunderstruck", m3u[1])
        assertEquals("AC DC - Thunderstruck", m3u[2])
        assertEquals("Garbage - #1 Crush", m3u[4])
        assertEquals("Unknown [dQw4w9WgXcQ]", m3u[5])
    }

    @Test
    fun `an external entity in a crafted file is never resolved`() {
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE playlist [<!ENTITY secret SYSTEM "file:///etc/hostname">]>
            <playlist><title>&secret;</title><trackList><track><location>a.mp3</location></track></trackList></playlist>
        """.trimIndent()
        val result = parse("evil.xspf", xml)
        assertTrue(result.playlists.all { it.name.isBlank() || it.name == "evil" })
    }

    private fun parse(name: String, text: String) = ForeignPlaylistParser.parse(name, text.toByteArray())
}
