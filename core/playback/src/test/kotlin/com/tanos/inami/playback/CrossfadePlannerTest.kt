package com.tanos.inami.playback

import com.tanos.inami.data.analysis.SongAnalysis
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossfadePlannerTest {
    private val duration = 200_000L
    private val user = 6_000L

    private fun rms(db: Double) = 10.0.pow(db / 20.0).toFloat()

    /** 80 blocks of 250 ms covering the last 20 s, levels in dBFS. */
    private fun song(
        outroDb: (Int) -> Double = { -14.0 },
        introDb: (Int) -> Double = { -14.0 },
        durationMs: Long = duration,
        current: Boolean = true,
        loudness: Double? = -14.0,
    ) = SongAnalysis(
        songId = 1,
        durationMs = durationMs,
        bpm = 120.0,
        tempoConfidence = 0.5,
        impact = 0.2,
        brightness = 0.1,
        density = 0.8,
        loudnessDbfs = loudness,
        intro = FloatArray(48) { rms(introDb(it)) },
        outro = FloatArray(80) { rms(outroDb(it)) },
        beatAnchorsMs = longArrayOf(1_000),
        isCurrent = current,
    )

    @Test
    fun `an ending that eases off a little keeps the listener's fade`() {
        val easing = song(outroDb = { index -> if (index < 60) -14.0 else -19.0 })
        val plan = CrossfadePlanner.plan(easing, song(), duration, duration, user)!!
        assertEquals(user, plan.fadeMs)
        assertEquals(user, plan.startRemainingMs)
        assertEquals(0L, plan.incomingStartMs)
    }

    @Test
    fun `trailing silence is skipped, the fade ends where the sound stops`() {
        val ending = song(outroDb = { index -> if (index >= 64) -90.0 else if (index < 44) -14.0 else -19.0 })
        val plan = CrossfadePlanner.plan(ending, song(), duration, duration, user)!!
        assertEquals(user + 4_000L, plan.startRemainingMs)
        assertEquals(user, plan.fadeMs)
    }

    @Test
    fun `an ending that already fades out gets a longer fade`() {
        val fading = song(outroDb = { index -> if (index < 44) -14.0 else -14.0 - (index - 44) * 0.8 })
        val plan = CrossfadePlanner.plan(fading, song(), duration, duration, user)!!
        assertTrue(plan.fadeMs > user)
        assertTrue(plan.fadeMs <= 12_000L)
    }

    @Test
    fun `an abrupt loud ending gets a short fade`() {
        val plan = CrossfadePlanner.plan(song(outroDb = { -12.0 }), song(), duration, duration, user)!!
        assertEquals(user / 2, plan.fadeMs)
    }

    @Test
    fun `silence at the start of the next song is skipped`() {
        val incoming = song(introDb = { if (it < 8) -90.0 else -14.0 })
        val plan = CrossfadePlanner.plan(song(), incoming, duration, duration, user)!!
        assertEquals(1_900L, plan.incomingStartMs)
    }

    @Test
    fun `untrustworthy data falls back to the fixed crossfade`() {
        assertNull(CrossfadePlanner.plan(null, song(), duration, duration, user))
        assertNull(CrossfadePlanner.plan(song(current = false), song(), duration, duration, user))
        assertNull(CrossfadePlanner.plan(song(loudness = null), song(), duration, duration, user))
        assertNull(CrossfadePlanner.plan(song(durationMs = duration + 10_000), song(), duration, duration, user))
        assertNull(CrossfadePlanner.plan(song(outroDb = { -90.0 }), song(), duration, duration, user))
    }

    @Test
    fun `a next song whose length does not match keeps its start`() {
        val incoming = song(introDb = { if (it < 8) -90.0 else -14.0 }, durationMs = 90_000)
        assertEquals(0L, CrossfadePlanner.plan(song(), incoming, duration, duration, user)!!.incomingStartMs)
    }
}
