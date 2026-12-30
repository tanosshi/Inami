package com.tanos.inami.feature.library.home.styles

import androidx.test.core.app.ApplicationProvider
import java.time.LocalDateTime
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class HomeSentencesTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val deck = HomeSentenceDeck.sentences(context.resources)
    private val everything = SentenceFact.entries.toSet()
    private val tuesdayEvening = LocalDateTime.of(2026, 12, 29, 19, 0)

    @Test
    fun `there are plenty of sentences and none twice`() {
        assertTrue("${deck.size}", deck.size > 60)
        assertEquals(deck.size, deck.map { it.id }.toSet().size)
        assertEquals(1, deck.groupingBy { it.text }.eachCount().values.max())
        assertTrue(deck.none { sentence -> Regex("""\{\w+\}""").findAll(sentence.text).any { found -> SentenceFact.entries.none { it.token == found.value } } })
    }

    @Test
    fun `every hour of the week has more than 25 to say, and something even without history`() {
        for (hour in 0 until 24 * 7) {
            val moments = sentenceMoments(tuesdayEvening.plusHours(hour.toLong()))
            val fitting = deck.filter { it.moment in moments }
            assertTrue("$moments ${fitting.size}", fitting.size > 25)
            assertTrue("$moments", fitting.count { it.needs.isEmpty() } >= 4)
        }
    }

    @Test
    fun `nothing repeats before everything that fits was said`() {
        val moments = sentenceMoments(tuesdayEvening)
        val fitting = deck.count { it.moment in moments }
        val said = mutableListOf<String>()
        repeat(fitting) { said += drawSentence(deck, moments, everything, said, Random(it))!!.id }
        assertEquals(fitting, said.toSet().size)

        assertEquals(said.first(), drawSentence(deck, moments, everything, said, Random(1))!!.id)
    }

    @Test
    fun `a sentence never mentions what is not known`() {
        repeat(200) { seed ->
            val drawn = drawSentence(deck, sentenceMoments(tuesdayEvening), setOf(SentenceFact.PICK), emptyList(), Random(seed))!!
            assertTrue(drawn.text, setOf(SentenceFact.PICK).containsAll(drawn.needs))
        }
    }

    @Test
    fun `it stays during a visit, changes with the part of the day and on the next start`() = runBlocking {
        val home = HomeSentenceDeck(context)
        val first = home.draw(context.resources, tuesdayEvening, everything)!!
        assertEquals(first, home.draw(context.resources, tuesdayEvening.plusHours(1), everything))

        val night = home.draw(context.resources, tuesdayEvening.plusHours(4), everything)!!
        assertNotEquals(first.id, night.id)

        val nextStart = HomeSentenceDeck(context).draw(context.resources, tuesdayEvening, everything)!!
        assertFalse(nextStart.id in setOf(first.id, night.id))
    }

    @Test
    fun `a sentence falls apart into words and facts`() {
        val sentence = HomeSentence("x", SentenceMoment.ANY, "First {last}, then {pick}. Deal?")

        assertEquals(
            listOf(
                SentencePiece.Words("First "),
                SentencePiece.Fact(SentenceFact.LAST),
                SentencePiece.Words(", then "),
                SentencePiece.Fact(SentenceFact.PICK),
                SentencePiece.Words(". Deal?"),
            ),
            sentence.pieces(),
        )
    }

    @Test
    fun `titles are said without their notes`() {
        assertEquals("Paper Lanterns", spokenTitle("Paper Lanterns (feat. Mira Holt) [Remastered 2011]"))
        assertEquals("Harbour Lights", spokenTitle("Harbour Lights - 2009 Remaster"))
        assertEquals("(Untitled)", spokenTitle("(Untitled)"))
        assertEquals("A very long name that never seems…", spokenTitle("A very long name that never seems to end at all"))
    }
}
