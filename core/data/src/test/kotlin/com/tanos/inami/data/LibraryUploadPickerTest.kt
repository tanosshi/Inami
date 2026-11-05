package com.tanos.inami.data

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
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
