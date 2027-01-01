package com.tanos.inami.data

import com.tanos.inami.common.bestRecordingFor
import com.tanos.inami.common.withVersionFromLink
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryUploadPickerTest {

    private fun upload(title: String, artist: String, backend: StreamSource, song: Boolean = false) = RemoteTrack(
        sourceId = title,
        sourceUrl = "https://example.com/$title",
        title = title,
        artist = artist,
        backend = backend,
        youtubeInfo = if (song) YouTubeMusicResultInfo(resultType = "song") else null,
    )

    @Test
    fun `youtube music song beats the official soundcloud upload`() {
        val soundCloud = LibraryUploadPicker.rank("Just for Me", "PinkPantheress", upload("Just for Me", "PinkPantheress", StreamSource.SOUNDCLOUD))!!
        val youTube = LibraryUploadPicker.rank("Just for Me", "PinkPantheress", upload("Just for Me", "PinkPantheress", StreamSource.NEWPIPE, song = true))!!
        assertTrue(youTube > soundCloud)
        assertTrue(LibraryUploadPicker.isFinal(youTube))
    }

    @Test
    fun `an upload crediting extra artists loses to the plain recording`() {
        val fanEdit = LibraryUploadPicker.rank(
            "It Was a Good Day",
            "Ice Cube",
            upload("Ice Cube - It Was A Good Day (feat. 2Pac & Eazy-E)", "2pactheking", StreamSource.SOUNDCLOUD),
        )!!
        val plain = LibraryUploadPicker.rank("It Was a Good Day", "Ice Cube", upload("It Was a Good Day", "Ice Cube", StreamSource.SOUNDCLOUD))!!
        assertFalse(fanEdit.clean)
        assertTrue(plain > fanEdit)
    }

    @Test
    fun `the artist's own soundcloud beats a fan's youtube upload`() {
        val fan = LibraryUploadPicker.rank("It Was a Good Day", "Ice Cube", upload("Ice cube it was a good day", "Payton Darling", StreamSource.NEWPIPE))!!
        val official = LibraryUploadPicker.rank("It Was a Good Day", "Ice Cube", upload("It Was A Good Day", "Ice Cube", StreamSource.SOUNDCLOUD))!!
        val topic = LibraryUploadPicker.rank("It Was a Good Day", "Ice Cube", upload("It Was a Good Day", "Ice Cube - Topic", StreamSource.NEWPIPE))!!
        assertFalse(fan.official)
        assertTrue(official > fan)
        assertTrue(topic > official)
    }

    @Test
    fun `soulseek and live versions are never picked`() {
        assertNull(LibraryUploadPicker.rank("Just for Me", "PinkPantheress", upload("Just for Me", "PinkPantheress", StreamSource.SOULSEEK)))
        assertNull(LibraryUploadPicker.rank("It Was a Good Day", "Ice Cube", upload("It Was a Good Day (Live)", "Ice Cube", StreamSource.NEWPIPE)))
    }

    @Test
    fun `stage sets, reactions and renditions are never picked`() {
        val rejected = listOf(
            Triple("Internet Girl", "KATSEYE", "KATSEYE - INTERNET GIRL (PERFORMANCE)"),
            Triple("BANG BANG", "IVE", "IVE - BANG BANG | Show! MusicCore | aired on MBC260214"),
            Triple("Backstabber", "Ke\$ha", "Ke\$ha - Backstabber Rock in Rio 2011"),
            Triple("every day", "bo en", "bo en - every day [8 bit; VRC6]"),
            Triple("Armed & Dangerous", "King Von", "King Von - Armed & Dangerous (Official Video)- REACTION"),
        )
        rejected.forEach { (title, artist, name) ->
            assertNull(name, LibraryUploadPicker.rank(title, artist, upload(name, "Some Channel", StreamSource.NEWPIPE)))
            assertTrue(name, LibraryUploadPicker.rank(title, artist, upload("$artist - $title", "Some Channel", StreamSource.NEWPIPE)) != null)
        }
        assertTrue(LibraryUploadPicker.rank("Reaction", "Artist", upload("Artist - Reaction", "Artist", StreamSource.NEWPIPE)) != null)
    }

    @Test
    fun `a soundcloud link naming another mix is rejected`() {
        val clubMix = upload("Hey Ya!", "Outkast", StreamSource.SOUNDCLOUD)
            .copy(sourceUrl = "https://soundcloud.com/outkast-music/hey-ya-radio-mix-club-mix")
        assertNull(LibraryUploadPicker.rank("Hey Ya!", "Outkast", clubMix))
    }

    @Test
    fun `a sped up upload named only by its link never plays as the song`() {
        val fan = upload("hole - petals", "v", StreamSource.SOUNDCLOUD)
            .copy(sourceUrl = "https://soundcloud.com/yomommaonmyballsnshit/hole-petals-sped-up?in=x", durationMs = 323_840L)
        assertNull(LibraryUploadPicker.rank("Petals", "Hole", fan))
        assertNull(listOf(fan).bestRecordingFor("Petals", "Hole"))
        val plain = fan.copy(sourceUrl = "https://soundcloud.com/someone/hole-petals")
        val official = upload("Petals", "Hole", StreamSource.NEWPIPE, song = true)
        assertTrue(LibraryUploadPicker.rank("Petals", "Hole", official)!! > LibraryUploadPicker.rank("Petals", "Hole", plain)!!)
    }

    @Test
    fun `an official title spelled with lookalike signs beats a low quality fan upload`() {
        val title = "D>E>A>T>H>M>E>T>A>L"
        val fan = upload("Panchiko - $title (low quality)", "taurus", StreamSource.SOUNDCLOUD)
            .copy(sourceUrl = "https://soundcloud.com/death-404630562/panchiko-d-e-a-t-h-m-e-t-a-l")
        assertNull(LibraryUploadPicker.rank(title, "Panchiko", fan))
        listOf('\u1433', '\u02C3', '\uFF1E').forEach { sign ->
            val official = LibraryUploadPicker.rank(title, "Panchiko", upload(title.replace('>', sign), "Panchiko", StreamSource.NEWPIPE))
            assertTrue("$sign", official != null && official.exact && LibraryUploadPicker.isSettled(official))
        }
        assertTrue(LibraryUploadPicker.rank(title, "Panchiko", upload("PANCHIKO - DEATHMETAL", "Panchiko", StreamSource.NEWPIPE)) != null)
        assertNull(LibraryUploadPicker.rank(title, "Panchiko", upload("DEATHMETAL (Live)", "Panchiko", StreamSource.NEWPIPE)))
    }

    @Test
    fun `an unnamed slowed copy is refused by its length and a link names it in lists`() {
        val fan = upload("hole - petals", "v", StreamSource.SOUNDCLOUD).copy(sourceUrl = "https://soundcloud.com/v/petals", durationMs = 323_840L)
        assertNull(LibraryUploadPicker.rank("Petals", "Hole", fan, 329_240L))
        val official = upload("Petals", "Hole", StreamSource.NEWPIPE, song = true).copy(durationMs = 335_000L)
        assertTrue(LibraryUploadPicker.rank("Petals", "Hole", official, 329_240L) != null)
        val named = fan.copy(sourceUrl = "https://soundcloud.com/v/petals-slowed-reverb").withVersionFromLink()
        assertEquals("hole - petals (slowed + reverb)", named.title)
        assertEquals("hole - petals", fan.withVersionFromLink().title)
    }

    @Test
    fun `an exact title beats one with extra words and long uploads lose without a known length`() {
        val extra = LibraryUploadPicker.rank("Hey Ya!", "Outkast", upload("Outkast - Hey Ya! 2003 HQ", "Outkast", StreamSource.NEWPIPE))!!
        val exact = LibraryUploadPicker.rank("Hey Ya!", "Outkast", upload("Outkast - Hey Ya! (Official Video)", "Outkast", StreamSource.NEWPIPE))!!
        assertTrue(exact > extra)
        val long = LibraryUploadPicker.rank("Hey Ya!", "Outkast", upload("Hey Ya!", "Outkast", StreamSource.NEWPIPE).copy(durationMs = 721_000L))!!
        val short = LibraryUploadPicker.rank("Hey Ya!", "Outkast", upload("Outkast - Hey Ya!", "Some Channel", StreamSource.NEWPIPE).copy(durationMs = 235_000L))!!
        assertFalse(long.plausibleLength)
        assertTrue(short > long)
    }
}
