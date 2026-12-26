package com.tanos.inami.provider.scrapers.recognition

import com.tanos.inami.data.recognition.HeardClip
import com.tanos.inami.data.recognition.RecognitionProblem
import com.tanos.inami.data.recognition.RecognitionStep
import com.tanos.inami.data.recognition.RecognizedSong
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShazamSongRecognizerTest {
    private val asked = mutableListOf<Long>()

    /** Sound arrives a little slower than an answer does, as on a phone. */
    private fun source(sample: Short) = SoundSource {
        flow {
            while (true) {
                emit(ShortArray(1_600) { index -> if (index % 40 < 20) sample else (-sample).toShort() })
                delay(2)
            }
        }
    }

    private fun match(title: String, fits: Boolean, recordings: Int = 1) =
        ShazamMatch(title, RecognizedSong(title, "Artist"), fits, recordings)

    private fun listen(sample: Short = 4_000, answer: (durationMs: Long) -> ShazamMatch?): List<RecognitionStep> = runBlocking {
        val lookup = FingerprintLookup { clip ->
            asked += clip.durationMs
            answer(clip.durationMs)
        }
        ShazamSongRecognizer(source(sample), lookup).listen().toList()
    }

    @Test
    fun `a clear match ends listening early`() {
        val steps = listen { match("Idol", fits = true) }
        assertEquals("Idol", (steps.last() as RecognitionStep.Found).song.title)
        assertEquals(listOf(4_000L), asked)
        assertTrue(RecognitionStep.Checking !in steps)
    }

    @Test
    fun `a doubtful first answer does not win from two others that agree`() {
        val steps = listen { ms -> if (ms < 5_000) match("Wrong", fits = false, recordings = 9) else match("Right", fits = false) }
        assertEquals("Right", (steps.last() as RecognitionStep.Found).song.title)
        assertEquals(3, asked.size)
    }

    @Test
    fun `when no answers agree the one with most recordings wins`() {
        val steps = listen { ms ->
            when {
                ms < 5_000 -> match("Wrong", fits = false, recordings = 2)
                ms < 10_000 -> match("Right", fits = false, recordings = 5)
                else -> match("Karaoke", fits = false, recordings = 1)
            }
        }
        assertEquals("Right", (steps.last() as RecognitionStep.Found).song.title)
    }

    @Test
    fun `a failed early check does not stop listening, and a failed last one keeps the clip`() {
        val steps = listen { throw IOException("no connection") }
        val failed = steps.last() as RecognitionStep.Failed
        assertEquals(RecognitionProblem.OFFLINE, failed.problem)
        assertEquals(12_000L, failed.clip?.durationMs)
        assertEquals(3, asked.size)
    }

    @Test
    fun `problems have their own names`() {
        assertEquals(RecognitionProblem.TOO_MANY_REQUESTS, (listen { throw ShazamException(429) }.last() as RecognitionStep.Failed).problem)
        assertEquals(RecognitionProblem.SERVICE_FAILED, (listen { throw ShazamException(500) }.last() as RecognitionStep.Failed).problem)
        val nothing = listen { null }.last() as RecognitionStep.Failed
        assertEquals(RecognitionProblem.NO_MATCH, nothing.problem)
        assertNull(nothing.clip)
    }

    @Test
    fun `silence is never sent`() {
        assertEquals(RecognitionStep.Failed(RecognitionProblem.MICROPHONE_MUTED), listen(sample = 0) { null }.last())
        assertEquals(RecognitionStep.Failed(RecognitionProblem.TOO_QUIET), listen(sample = 10) { null }.last())
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `a microphone that will not open is reported`() = runBlocking {
        val broken = SoundSource { flow { throw SoundUnavailableException(RecognitionProblem.MICROPHONE_UNAVAILABLE) } }
        val steps = ShazamSongRecognizer(broken) { null }.listen().toList()
        assertEquals(listOf(RecognitionStep.Failed(RecognitionProblem.MICROPHONE_UNAVAILABLE)), steps)
    }

    @Test
    fun `asking again about a clip can still find the song`() = runBlocking {
        val step = ShazamSongRecognizer(source(0)) { match("Idol", fits = false) }.identify(HeardClip("sig", 12_000))
        assertEquals("Idol", (step as RecognitionStep.Found).song.title)
    }

    @Test
    fun `reads an answer`() {
        val answer = """
            {"matches":[{"id":"1","frequencyskew":-4.0e-05},{"id":"2","frequencyskew":0.002}],
             "track":{"key":"627292142","title":"Super Freaky Girl","subtitle":"Nicki Minaj",
              "images":{"coverart":"https://img/a.jpg"},"url":"https://www.shazam.com/track/627292142/super-freaky-girl",
              "sections":[{"type":"SONG","metadata":[{"title":"Album","text":"Pink Friday 2"}]},{"type":"RELATED"}]}}
        """
        val match = parseShazamMatch(answer)
        assertNotNull(match)
        assertEquals("Super Freaky Girl", match!!.song.title)
        assertEquals("Nicki Minaj", match.song.artist)
        assertEquals("Pink Friday 2", match.song.album)
        assertEquals("https://img/a.jpg", match.song.artworkUrl)
        assertTrue(match.fits)
        assertEquals(2, match.recordings)
        assertNull(parseShazamMatch("""{"matches":[],"retryms":9000}"""))
    }
}
