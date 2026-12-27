package com.tanos.inami.data.discord

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The answers are what the services sent on 2026-12-27. */
class NsfwCoverFilterTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `the surest vote for the verdict counts`() {
        val score = NsfwAnswers.categorize(
            """{"data":{"classification":"nsfw","confidence":37.14,"nsfw":true,"porn":false,"second_pass":{"classification":"nsfw","confidence":93.36}},"quota":199,"status":"OK"}""",
        )
        assertEquals(0.9336, score!!, 0.0001)
        assertTrue(score > NsfwCoverFilter.NSFW_ABOVE)
    }

    @Test
    fun `a neutral verdict stays neutral when one model disagreed`() {
        val answer = """{"data":{"classification":"neutral","confidence":100.0,"nsfw":false,"porn":false,"second_pass":{"classification":"nsfw","confidence":95.04},"tiebreaker":{"classification":"neutral","confidence":99.83}},"status":"OK"}"""
        assertEquals(0.0, NsfwAnswers.categorize(answer)!!, 0.0)
    }

    @Test
    fun `no verdict hands the cover to the next service`() {
        assertNull(NsfwAnswers.categorize("""{"status":"NOQUOTA","reason":"The quota of your API key has depleted."}"""))
        assertNull(NsfwAnswers.categorize("<html>502</html>"))
        assertNull(NsfwAnswers.freepik("event: error\ndata: null\n\n"))
        assertNull(NsfwAnswers.marqo(""))
    }

    @Test
    fun `space answers are read from the event stream`() {
        assertEquals("abc", NsfwAnswers.event("""{"event_id":"abc"}"""))
        val freepik = "event: heartbeat\ndata: null\n\nevent: complete\ndata: [\"NSFW Probability Scores:\\nHigh: 0.0035\\nMedium: 0.8398\\nLow: 0.8398\\nNeutral: 0.1572\\n\", \"NSFW Classification (Medium):\\nTrue\"]\n\n"
        assertEquals(0.8398, NsfwAnswers.freepik(freepik)!!, 0.0001)
        val marqo = "event: complete\ndata: [{\"label\": \"SFW\", \"confidences\": [{\"label\": \"SFW\", \"confidence\": 0.45}, {\"label\": \"NSFW\", \"confidence\": 0.55}]}, \"Inference time: 0.12 seconds\"]\n\n"
        val score = NsfwAnswers.marqo(marqo)!!
        assertEquals(0.55, score, 0.0001)
        assertFalse(score > NsfwCoverFilter.NSFW_ABOVE)
    }

    @Test
    fun `verdicts survive a restart, hold no address and stay bounded`() {
        val file = folder.newFile()
        CoverVerdicts(file, limit = 2).apply {
            set("https://covers.example/1.jpg", true)
            set("https://covers.example/2.jpg", true)
            set("https://covers.example/3.jpg", false)
        }
        val again = CoverVerdicts(file, limit = 2)
        assertNull(again["https://covers.example/1.jpg"])
        assertEquals(true, again["https://covers.example/2.jpg"])
        assertEquals(false, again["https://covers.example/3.jpg"])
        assertFalse("example" in file.readText())
    }
}
