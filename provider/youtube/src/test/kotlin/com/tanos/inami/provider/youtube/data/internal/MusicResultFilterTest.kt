package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicResultFilterTest {

    @Test
    fun `talks, explainers and podcasts are not music`() {
        assertFalse(isMusic("What is imposter syndrome and how can you combat it? - Elizabeth Cox", "TED-Ed", 259))
        assertFalse(isMusic("Lean Into Imposter Syndrome, Don't Give In to It", "Harvard Business Review", 268))
        assertFalse(isMusic("6 Signs You Might Have Impostor Syndrome", "Psych2Go", 264))
        assertFalse(isMusic("Imposter Syndrome: Why you have it & How to Overcome it", "struthless", 619))
        assertFalse(isMusic("ADHD & Imposter Syndrome", "Dr. Sharon Saline", 2490))
        assertFalse(isMusic("Physician Burnout, Imposter Syndrome, Mindfulness - Gail Gazelle MD, Harvard Institute of Coaching", "GailGazelle", 506))
    }

    @Test
    fun `songs with talk-like titles stay`() {
        assertTrue(isMusic("Impostor Syndrome", "Sidney Gish", 295))
        assertTrue(isMusic("Drake - Signs", "Drake", 230))
        assertTrue(isMusic("Arctic Monkeys - Why'd You Only Call Me When You're High? (Official Video)", "Arctic Monkeys", 190))
        assertTrue(isMusic("Kindness Impostor Syndrome 1 HOUR LOOP (Best Part Only)", "FreezaGamer", 3678))
        assertTrue(isMusic("How Do I Live", "LeAnn Rimes", 260))
    }

    @Test
    fun `long fan compilations titled as a sentence are not music`() {
        assertFalse(isMusic("ILLIT forgot that they’re idols 💔", "rohaalit", 630))
        assertFalse(isMusic("every member of ILLIT is weird", "jiwooyo", 484))
        assertFalse(isMusic("BTS have entered their No-Filter era", "btsbunt", 684))
        assertTrue(isMusic("Dreams Of A Better Tomorrow", "Aphex Gemini", 520))
        assertTrue(isMusic("Komm, süsser Tod - M-10 Director's Edit Version", "Arianne", 473))
    }

    private fun isMusic(title: String, channel: String, seconds: Long) = MusicResultFilter.isMusic(
        RemoteTrack(
            sourceId = title,
            sourceUrl = "https://example.test/$title",
            title = title,
            artist = channel,
            durationMs = seconds * 1000,
            backend = StreamSource.NEWPIPE,
            youtubeInfo = YouTubeMusicResultInfo(videoId = "id"),
        ),
    )
}
