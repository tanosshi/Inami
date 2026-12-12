package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchCreditConsensusTest {

    private val youtube = listOf(
        track("Jealousy", "3rd Coast"),
        track("3rd Coast", "Jealousy"),
        track("3rd Coast", "Jealousy"),
        track("Jealousy", "3rd Coast"),
        track("3rd Coast", "My Jealousy"),
    )
    private val soundCloud = listOf(
        track("Jealousy", "3rd Coast", StreamSource.SOUNDCLOUD),
        track("3rd Coast-My jealousy", "3", StreamSource.SOUNDCLOUD),
        track("Jealousy (Extended ver.)", "3rd Coast", StreamSource.SOUNDCLOUD),
    )

    private val fixed = SearchCreditConsensus.apply(
        mapOf(StreamSource.NEWPIPE to youtube, StreamSource.SOUNDCLOUD to soundCloud),
    )

    @Test
    fun `title-first uploads are swapped back to the artist the others credit`() {
        assertEquals(List(4) { "3rd Coast" }, fixed.getValue(StreamSource.NEWPIPE).take(4).map { it.artist })
        assertEquals(listOf("Jealousy", "Jealousy", "Jealousy", "Jealousy"), fixed.getValue(StreamSource.NEWPIPE).take(4).map { it.title })
        assertEquals("My Jealousy" to "3rd Coast", fixed.getValue(StreamSource.NEWPIPE)[4].let { it.title to it.artist })
    }

    @Test
    fun `a title led by the agreed artist is split off an unrelated uploader name`() {
        val row = fixed.getValue(StreamSource.SOUNDCLOUD)[1]
        assertEquals("3rd Coast" to "My jealousy", row.artist to row.title)
    }

    @Test
    fun `correct rows stay untouched`() {
        assertEquals(soundCloud[2], fixed.getValue(StreamSource.SOUNDCLOUD)[2])
        assertEquals(youtube[0], fixed.getValue(StreamSource.NEWPIPE)[0])
    }

    @Test
    fun `a song sharing a name with its artist is left alone`() {
        val selfTitled = listOf(track("Bad Company", "Bad Company"), track("Feel Like Makin' Love", "Bad Company"), track("Shooting Star", "Bad Company"), track("Ready for Love", "Bad Company"))
        val result = SearchCreditConsensus.apply(mapOf(StreamSource.NEWPIPE to selfTitled))
        assertEquals(selfTitled, result.getValue(StreamSource.NEWPIPE))
    }

    @Test
    fun `a song name in the artist slot never outvotes the real artist`() {
        val rows = listOf(
            track("Imposter Syndrome", "Sidney Gish"),
            track("Sidney Gish", "Imposter Syndrome"),
            track("Imposter Syndrome", "Sidney Gish"),
            track("Imposter Syndrome", "Willow"),
            track("Sidney Gish [Slowed]", "Imposter Syndrome", StreamSource.SOUNDCLOUD),
            track("best part", "Imposter syndrome", StreamSource.SOUNDCLOUD),
            track("Imposter Syndrome (Audiotree Live Version)", "Sidney Gish", StreamSource.SOUNDCLOUD),
        )
        val fixed = SearchCreditConsensus.apply(rows.groupBy { it.backend }).values.flatten()
        assertEquals("Sidney Gish" to "Imposter Syndrome", fixed[1].artist to fixed[1].title)
        assertEquals("Willow" to "Imposter Syndrome", fixed[3].artist to fixed[3].title)
        assertEquals("Sidney Gish" to "Imposter Syndrome [Slowed]", fixed[4].artist to fixed[4].title)
        assertEquals(rows[0], fixed[0])
    }

    @Test
    fun `title-first uploads with extras and piped channel credits take the agreed artist`() {
        val rows = listOf(
            track("Where's My Juul??", "Full Tac"),
            track("Where's My Juul?? ft. Lil Mariko", "Full Tac"),
            track("Full Tac {Emoticon 200bpm Bootleg}", "Where's My Juul?? feat. Lil Mariko", StreamSource.SOUNDCLOUD),
            track("Full Tac ft. Lil Mariko", "Where's My Juul?? (Puffbar Remix)", StreamSource.SOUNDCLOUD),
            track("Mars Argo sped up", "Using you", StreamSource.SOUNDCLOUD),
            track("Using You", "Mars Argo"),
            track("Using You", "Mars Argo", StreamSource.SOUNDCLOUD),
            track("The Fire Is Gone", "ULTRAKILL Soundtrack | Heaven Pierce Her"),
            track("The Fire Is Gone (for Music Box)", "Heaven Pierce Her"),
        )
        val fixed = SearchCreditConsensus.apply(rows.groupBy { it.backend }).values.flatten().associateBy { it.sourceId }
        fun row(i: Int) = fixed.getValue(rows[i].sourceId).let { it.artist to it.title }
        assertEquals("Full Tac" to "Where's My Juul?? feat. Lil Mariko {Emoticon 200bpm Bootleg}", row(2))
        assertEquals("Full Tac ft. Lil Mariko" to "Where's My Juul?? (Puffbar Remix)", row(3))
        assertEquals("Mars Argo" to "Using you (sped up)", row(4))
        assertEquals("Heaven Pierce Her" to "The Fire Is Gone", row(7))
    }

    @Test
    fun `a tie goes to the short name and piped credits drop the soundtrack label`() {
        val song = "show me the sky. show me how to live"
        val rows = listOf(
            track(song, "AZALI"),
            track(song, "AZALI", StreamSource.SOUNDCLOUD),
            track("AZALI", song, StreamSource.SOUNDCLOUD),
            track("AZALI", song, StreamSource.SOUNDCLOUD),
            track("The Fire Is Gone (for Piano, Saxophone, and Trumpet)", "ULTRAKILL Soundtrack | Heaven Pierce Her"),
            track("The Fire Is Gone (for Piano, Saxophone, and Trumpet)", "ULTRAKILL OST Extended | Heaven Pierce Her"),
        )
        val fixed = SearchCreditConsensus.apply(rows.groupBy { it.backend }).values.flatten().associateBy { it.sourceId }
        fun row(i: Int) = fixed.getValue(rows[i].sourceId).let { it.artist to it.title }
        assertEquals("AZALI" to song, row(2))
        assertEquals("Heaven Pierce Her", row(4).first)
        assertEquals("Heaven Pierce Her", row(5).first)
    }

    @Test
    fun `a one-letter-off credit takes the spelling the others use`() {
        val rows = listOf(
            track("7 rings", "Ariana Grande"),
            track("Into You", "Ariana Grande"),
            track("Positions (Rock Version)", "Arianna Grande", StreamSource.SOUNDCLOUD),
            track("Break Free (MM Remix)", "Arianna Grande Ft Zedd", StreamSource.SOUNDCLOUD),
        )
        val fixed = SearchCreditConsensus.apply(rows.groupBy { it.backend }).values.flatten().associateBy { it.sourceId }
        assertEquals("Ariana Grande", fixed.getValue(rows[2].sourceId).artist)
        assertEquals("Ariana Grande Ft Zedd", fixed.getValue(rows[3].sourceId).artist)
        assertEquals("Ariana Grande", fixed.getValue(rows[0].sourceId).artist)
    }

    @Test
    fun `the agreed artist trailing or leading a song with version words is split off`() {
        val rows = listOf(
            track("PICNIC", "SEAPOOL"),
            track("Shishuu", "SEAPOOL"),
            track("Low pop baby", "SEAPOOL"),
            track("seapool (tt version) Extended", "mu", StreamSource.SOUNDCLOUD),
            track("SEAPOOL | SLOWED", "mu"),
            track("Mu-SEAPOOL loop", "ZUZU"),
        )
        val fixed = SearchCreditConsensus.apply(rows.groupBy { it.backend }).values.flatten().associateBy { it.sourceId }
        fun row(i: Int) = fixed.getValue(rows[i].sourceId).let { it.artist to it.title }
        assertEquals("SEAPOOL" to "mu (tt version) (Extended)", row(3))
        assertEquals("SEAPOOL" to "mu (SLOWED)", row(4))
        assertEquals("SEAPOOL" to "Mu (loop)", row(5))
    }

    private fun track(title: String, artist: String, backend: StreamSource = StreamSource.NEWPIPE) = RemoteTrack(
        sourceId = "$artist-$title-$backend",
        sourceUrl = "https://example.test/$backend/$artist/$title",
        title = title,
        artist = artist,
        backend = backend,
    )
}
