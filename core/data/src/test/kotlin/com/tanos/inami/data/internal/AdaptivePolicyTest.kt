package com.tanos.inami.data.internal

import com.tanos.inami.model.AdaptiveChangeKind
import com.tanos.inami.model.AdaptiveState
import com.tanos.inami.model.AdaptiveSuggestionKind
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptivePolicyTest {

    private val sources = listOf("LRCLIB", "Genius", "Kugou", "NetEase")

    private fun race(state: AdaptiveState, useful: Set<String>, failed: Set<String> = emptySet(), now: Long = 0L) =
        AdaptivePolicy.applyRace(
            state,
            "lyrics",
            sources.associateWith {
                when (it) {
                    in useful -> SourceOutcome.USEFUL
                    in failed -> SourceOutcome.FAILED
                    else -> SourceOutcome.EMPTY
                }
            },
            now,
        )

    private fun AdaptiveState.status(source: String) = sources["lyrics:$source"]?.status

    @Test
    fun `skip aware ranking needs a real skip habit`() {
        assertNull(AdaptivePolicy.skipAwareSuggestion(skips = 9, fullPlays = 40))
        assertNull(AdaptivePolicy.skipAwareSuggestion(skips = 10, fullPlays = 90))

        val offered = AdaptivePolicy.skipAwareSuggestion(skips = 30, fullPlays = 70)

        assertEquals(AdaptiveSuggestionKind.SKIP_AWARE_RANKING, offered?.kind)
        assertTrue(offered!!.detail.contains("30%"))
    }

    @Test
    fun `smart shuffle is only offered when shuffling is the norm`() {
        assertNull(AdaptivePolicy.smartShuffleSuggestion(shuffleOns = 7, modeChanges = 7))
        assertNull(AdaptivePolicy.smartShuffleSuggestion(shuffleOns = 8, modeChanges = 20))
        assertEquals(
            AdaptiveSuggestionKind.SMART_SHUFFLE,
            AdaptivePolicy.smartShuffleSuggestion(shuffleOns = 14, modeChanges = 20)?.kind,
        )
    }

    @Test
    fun `wifi only downloads need repeated failures after an attempt`() {
        assertNull(AdaptivePolicy.wifiOnlySuggestion(failures = 1, starts = 10))
        assertNull(AdaptivePolicy.wifiOnlySuggestion(failures = 3, starts = 0))
        assertEquals(
            AdaptiveSuggestionKind.WIFI_ONLY_DOWNLOADS,
            AdaptivePolicy.wifiOnlySuggestion(failures = 3, starts = 10)?.kind,
        )
    }

    @Test
    fun `a source that is never useful while others are gets slowed`() {
        var state = AdaptiveState()
        repeat(AdaptivePolicy.SLOW_AFTER) { state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase")) }
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))
        assertEquals(SourceHealthStatus.HEALTHY, state.status("LRCLIB"))
        assertEquals(AdaptiveChangeKind.SOURCE_SLOWED, state.changes.single().kind)
    }

    @Test
    fun `lookups nobody can answer punish nobody`() {
        var state = AdaptiveState()
        repeat(40) { state = race(state, useful = emptySet()) }
        assertTrue(state.sources.values.all { it.status == SourceHealthStatus.HEALTHY })
        assertTrue(state.changes.isEmpty())
    }

    @Test
    fun `a slowed source still useless goes off, then retries after a week`() {
        var state = AdaptiveState()
        repeat(AdaptivePolicy.SLOW_AFTER + AdaptivePolicy.OFF_AFTER_SLOWED_ATTEMPTS) {
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"))
        }
        assertEquals(SourceHealthStatus.OFF, state.status("Kugou"))
        val offAt = state.sources.getValue("lyrics:Kugou").statusSinceMs
        state = AdaptivePolicy.retryDue(state, offAt + AdaptivePolicy.RETRY_AFTER_MS)
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))
        assertEquals(AdaptiveChangeKind.SOURCE_RETRY, state.changes.first().kind)
    }

    @Test
    fun `races cut short by their deadline never switch a source off`() {
        var state = AdaptiveState()
        repeat(AdaptivePolicy.SLOW_AFTER + AdaptivePolicy.OFF_AFTER_SLOWED_ATTEMPTS + 20) {
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), failed = setOf("Kugou"))
        }
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))
    }

    @Test
    fun `one empty answer is not enough to switch a source off`() {
        var state = AdaptiveState()
        repeat(AdaptivePolicy.SLOW_AFTER + AdaptivePolicy.OFF_AFTER_SLOWED_ATTEMPTS) { index ->
            state = race(
                state,
                useful = setOf("LRCLIB", "Genius", "NetEase"),
                failed = if (index == AdaptivePolicy.SLOW_AFTER) emptySet() else setOf("Kugou"),
            )
        }
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))
    }

    @Test
    fun `verdicts saved under the old miss rule are dropped`() {
        var state = AdaptiveState()
        repeat(AdaptivePolicy.SLOW_AFTER + AdaptivePolicy.OFF_AFTER_SLOWED_ATTEMPTS) {
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"))
        }
        assertEquals(SourceHealthStatus.OFF, state.status("Kugou"))

        val migrated = AdaptivePolicy.migratedHealth(state)

        assertEquals(SourceHealthStatus.HEALTHY, migrated.status("Kugou"))
        assertEquals(AdaptiveState.HEALTH_VERSION, migrated.healthVersion)
        assertTrue(migrated.changes.none { it.kind in setOf(AdaptiveChangeKind.SOURCE_OFF, AdaptiveChangeKind.SOURCE_SLOWED) })
    }

    @Test
    fun `a slowed source that answers again recovers`() {
        var state = AdaptiveState()
        repeat(AdaptivePolicy.SLOW_AFTER) { state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase")) }
        repeat(AdaptivePolicy.RECOVER_USEFUL) { state = race(state, useful = setOf("LRCLIB", "Kugou")) }
        assertEquals(SourceHealthStatus.HEALTHY, state.status("Kugou"))
    }

    @Test
    fun `mostly failing sources slow down even with some answers`() {
        var state = AdaptiveState()
        repeat(AdaptivePolicy.SLOW_AFTER) { index ->
            state = race(state, useful = setOf("LRCLIB", "Genius") + if (index % 4 == 0) setOf("NetEase") else emptySet(), failed = setOf("NetEase"))
        }
        assertEquals(SourceHealthStatus.SLOWED, state.status("NetEase"))
    }

    @Test
    fun `never slows the last sources running at full speed`() {
        var state = AdaptiveState()
        repeat(60) { state = race(state, useful = setOf("LRCLIB")) }
        val fullSpeed = state.sources.values.count { it.status == SourceHealthStatus.HEALTHY }
        assertTrue(fullSpeed >= 2)
    }

    @Test
    fun `pinned sources stay at full speed`() {
        var state = AdaptiveState()
        state = race(state, useful = setOf("LRCLIB"))
        state = AdaptivePolicy.restore(state, "lyrics:Kugou", keepOn = true, nowMs = 0L)
        repeat(30) { state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase")) }
        assertEquals(SourceHealthStatus.HEALTHY, state.status("Kugou"))
    }

    @Test
    fun `bedtime clusters evening starts and ignores daytime`() {
        val starts = listOf(23 * 60 + 20, 23 * 60 + 45, 10, 14 * 60, 23 * 60 + 50)
        assertEquals(23 * 60 + 45, AdaptivePolicy.bedtimeMinutes(starts))
    }

    @Test
    fun `scattered sleep timers suggest nothing`() {
        assertNull(AdaptivePolicy.bedtimeMinutes(listOf(20 * 60, 22 * 60 + 30, 2 * 60)))
        assertNull(AdaptivePolicy.bedtimeMinutes(listOf(23 * 60, 23 * 60 + 10)))
    }

    @Test
    fun `slow online starts need enough loads`() {
        assertNull(AdaptivePolicy.slowStreamStartMs(loads = 3, totalMs = 30_000))
        assertNull(AdaptivePolicy.slowStreamStartMs(loads = 10, totalMs = 10_000))
        assertEquals(3_000L, AdaptivePolicy.slowStreamStartMs(loads = 10, totalMs = 30_000))
    }

    @Test
    fun `shortcuts keep sections opened often, most first`() {
        val opens = mapOf("Theme" to 2L, "Lyrics" to 9L, "Playback" to 4L)
        assertEquals(listOf("Lyrics", "Playback"), AdaptivePolicy.shortcuts(opens))
    }
}
