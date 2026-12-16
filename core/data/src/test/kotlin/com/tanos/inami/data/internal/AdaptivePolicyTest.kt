package com.tanos.inami.data.internal

import com.tanos.inami.model.AdaptiveChangeKind
import com.tanos.inami.model.AdaptiveState
import com.tanos.inami.model.AdaptiveSuggestionKind
import com.tanos.inami.model.AdaptiveTuning
import com.tanos.inami.model.AmbienceSound
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome
import com.tanos.inami.model.StreamFallbackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptivePolicyTest {

    private val sources = listOf("LRCLIB", "Genius", "Kugou", "NetEase")
    private val day = 24 * 60 * 60 * 1000L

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
        assertNull(AdaptivePolicy.skipAwareSuggestion(skips = 29, fullPlays = 100))
        assertNull(AdaptivePolicy.skipAwareSuggestion(skips = 30, fullPlays = 170))

        val offered = AdaptivePolicy.skipAwareSuggestion(skips = 30, fullPlays = 70)

        assertEquals(AdaptiveSuggestionKind.SKIP_AWARE_RANKING, offered?.kind)
        assertTrue(offered!!.detail.contains("30%"))
    }

    @Test
    fun `smart shuffle is only offered when shuffling is the norm`() {
        assertNull(AdaptivePolicy.smartShuffleSuggestion(shuffleOns = 24, modeChanges = 24))
        assertNull(AdaptivePolicy.smartShuffleSuggestion(shuffleOns = 25, modeChanges = 60))
        assertEquals(
            AdaptiveSuggestionKind.SMART_SHUFFLE,
            AdaptivePolicy.smartShuffleSuggestion(shuffleOns = 40, modeChanges = 60)?.kind,
        )
    }

    @Test
    fun `wifi only downloads need repeated failures after an attempt`() {
        assertNull(AdaptivePolicy.wifiOnlySuggestion(failures = 4, starts = 10))
        assertNull(AdaptivePolicy.wifiOnlySuggestion(failures = 5, starts = 0))
        assertEquals(
            AdaptiveSuggestionKind.WIFI_ONLY_DOWNLOADS,
            AdaptivePolicy.wifiOnlySuggestion(failures = 5, starts = 10)?.kind,
        )
    }

    @Test
    fun `a source that is never useful while others are gets slowed only after a long run`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER - 1) {
            now += day
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        }
        assertEquals(SourceHealthStatus.HEALTHY, state.status("Kugou"))
        assertTrue(state.changes.isEmpty())

        now += day
        state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))
        assertEquals(SourceHealthStatus.HEALTHY, state.status("LRCLIB"))
        assertEquals(AdaptiveChangeKind.SOURCE_SLOWED, state.changes.single().kind)
    }

    @Test
    fun `a short session of lookups cannot slow a source`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(60) {
            now += 60_000L
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        }
        assertEquals(SourceHealthStatus.HEALTHY, state.status("Kugou"))
        assertTrue(state.changes.isEmpty())

        now += AdaptivePolicy.MIN_EVIDENCE_MS
        state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)

        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))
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
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER + AdaptivePolicy.OFF_AFTER_SLOWED_ATTEMPTS) {
            now += day
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        }
        assertEquals(SourceHealthStatus.OFF, state.status("Kugou"))
        val offAt = state.sources.getValue("lyrics:Kugou").statusSinceMs
        state = AdaptivePolicy.retryDue(state, offAt + AdaptivePolicy.RETRY_AFTER_MS)
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))
        assertEquals(AdaptiveChangeKind.SOURCE_RETRY, state.changes.first().kind)
    }

    @Test
    fun `a slowed source waits before it is turned off`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER) {
            now += day
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        }
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))
        val slowedAt = state.sources.getValue("lyrics:Kugou").statusSinceMs

        repeat(AdaptivePolicy.OFF_AFTER_SLOWED_ATTEMPTS + 5) {
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = slowedAt + 60_000L)
        }
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))

        state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = slowedAt + AdaptivePolicy.OFF_MIN_SLOWED_MS + 1)

        assertEquals(SourceHealthStatus.OFF, state.status("Kugou"))
    }

    @Test
    fun `races cut short by their deadline never switch a source off`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER + AdaptivePolicy.OFF_AFTER_SLOWED_ATTEMPTS + 20) {
            now += day
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), failed = setOf("Kugou"), now = now)
        }
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))
    }

    @Test
    fun `one empty answer is not enough to switch a source off`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER + AdaptivePolicy.OFF_AFTER_SLOWED_ATTEMPTS) { index ->
            now += day
            state = race(
                state,
                useful = setOf("LRCLIB", "Genius", "NetEase"),
                failed = if (index == AdaptivePolicy.SLOW_AFTER) emptySet() else setOf("Kugou"),
                now = now,
            )
        }
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))
    }

    @Test
    fun `verdicts saved under the old miss rule are dropped`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER + AdaptivePolicy.OFF_AFTER_SLOWED_ATTEMPTS) {
            now += day
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        }
        assertEquals(SourceHealthStatus.OFF, state.status("Kugou"))

        val migrated = AdaptivePolicy.migratedHealth(state, nowMs = now + day)

        assertEquals(SourceHealthStatus.HEALTHY, migrated.status("Kugou"))
        assertEquals(AdaptiveState.HEALTH_VERSION, migrated.healthVersion)
        assertTrue(migrated.changes.none { it.kind in setOf(AdaptiveChangeKind.SOURCE_OFF, AdaptiveChangeKind.SOURCE_SLOWED) })
    }

    @Test
    fun `a slowed source that answers again recovers`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER) {
            now += day
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        }
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))

        repeat(AdaptivePolicy.RECOVER_USEFUL) {
            now += day
            state = race(state, useful = setOf("LRCLIB", "Kugou"), now = now)
        }
        assertEquals(SourceHealthStatus.HEALTHY, state.status("Kugou"))
    }

    @Test
    fun `a slowed source cannot flip back within the hold window`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER) {
            now += day
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        }
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))
        val slowedAt = state.sources.getValue("lyrics:Kugou").statusSinceMs

        now = slowedAt + AdaptivePolicy.STATUS_HOLD_MS - 1
        repeat(AdaptivePolicy.RECOVER_USEFUL) {
            state = race(state, useful = setOf("LRCLIB", "Genius", "Kugou"), now = now)
        }
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))

        now = slowedAt + AdaptivePolicy.STATUS_HOLD_MS + 1
        state = race(state, useful = setOf("LRCLIB", "Genius", "Kugou"), now = now)
        assertEquals(SourceHealthStatus.HEALTHY, state.status("Kugou"))
    }

    @Test
    fun `a recovered source starts a clean window and cannot slow again right away`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER) {
            now += day
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        }
        repeat(AdaptivePolicy.RECOVER_USEFUL) {
            now += day
            state = race(state, useful = setOf("LRCLIB", "Kugou"), now = now)
        }
        assertEquals(SourceHealthStatus.HEALTHY, state.status("Kugou"))
        assertTrue(state.sources.getValue("lyrics:Kugou").recent.isEmpty())
        val recoveredAt = state.sources.getValue("lyrics:Kugou").statusSinceMs

        repeat(AdaptivePolicy.SLOW_AFTER - 1) {
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), failed = setOf("Kugou"), now = recoveredAt)
        }
        assertEquals(SourceHealthStatus.HEALTHY, state.status("Kugou"))

        state = race(
            state,
            useful = setOf("LRCLIB", "Genius", "NetEase"),
            failed = setOf("Kugou"),
            now = recoveredAt + AdaptivePolicy.STATUS_HOLD_MS + 1,
        )
        assertEquals(SourceHealthStatus.SLOWED, state.status("Kugou"))
    }

    @Test
    fun `a source that mostly fails slows down even when it sometimes answers`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER) { index ->
            now += day
            state = race(
                state,
                useful = setOf("LRCLIB", "Genius") + if (index % 10 == 0) setOf("NetEase") else emptySet(),
                failed = setOf("NetEase"),
                now = now,
            )
        }
        assertEquals(SourceHealthStatus.SLOWED, state.status("NetEase"))
    }

    @Test
    fun `a source that keeps answering in its last 20 is not slowed for failures`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER) { index ->
            now += day
            state = race(
                state,
                useful = setOf("LRCLIB", "Genius") + if (index % 4 == 0) setOf("NetEase") else emptySet(),
                failed = setOf("NetEase"),
                now = now,
            )
        }
        assertEquals(SourceHealthStatus.HEALTHY, state.status("NetEase"))
    }

    @Test
    fun `never slows the last sources running at full speed`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(60) {
            now += day
            state = race(state, useful = setOf("LRCLIB"), now = now)
        }
        val fullSpeed = state.sources.values.count { it.status == SourceHealthStatus.HEALTHY }
        assertTrue(fullSpeed >= 2)
    }

    @Test
    fun `a tag field with two sources can slow the one that keeps failing`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER) {
            now += day
            state = AdaptivePolicy.applyRace(
                state,
                "tags.genres",
                mapOf("Last.fm" to SourceOutcome.USEFUL, "Discogs" to SourceOutcome.FAILED),
                now,
            )
        }
        assertEquals(SourceHealthStatus.SLOWED, state.sources["tags.genres:Discogs"]?.status)
        assertEquals(SourceHealthStatus.HEALTHY, state.sources["tags.genres:Last.fm"]?.status)
        assertTrue(state.changes.single().detail.isNotBlank())
    }

    @Test
    fun `a tag field never slows its last healthy source`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(60) {
            now += day
            state = AdaptivePolicy.applyRace(
                state,
                "tags.identity",
                mapOf("iTunes" to SourceOutcome.FAILED, "MusicBrainz" to SourceOutcome.FAILED),
                now,
            )
        }
        assertTrue(state.sources.values.any { it.status == SourceHealthStatus.HEALTHY })
    }

    @Test
    fun `pinned sources stay at full speed`() {
        var state = AdaptiveState()
        var now = day
        state = race(state, useful = setOf("LRCLIB"), now = now)
        state = AdaptivePolicy.restore(state, "lyrics:Kugou", keepOn = true, nowMs = now)
        repeat(30) {
            now += day
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        }
        assertEquals(SourceHealthStatus.HEALTHY, state.status("Kugou"))
    }

    @Test
    fun `a verdict lapses after three weeks and has to be earned again`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(AdaptivePolicy.SLOW_AFTER) {
            now += day
            state = race(state, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        }
        val slowedAt = state.sources.getValue("lyrics:Kugou").statusSinceMs
        assertTrue(AdaptivePolicy.lapsed(state, slowedAt + AdaptivePolicy.VERDICT_LIFETIME_MS - 1) === state)

        now = slowedAt + AdaptivePolicy.VERDICT_LIFETIME_MS
        val lapsed = AdaptivePolicy.lapsed(state, now)

        assertEquals(SourceHealthStatus.HEALTHY, lapsed.status("Kugou"))
        assertTrue(lapsed.sources.getValue("lyrics:Kugou").recent.isEmpty())
        assertEquals(AdaptiveChangeKind.SOURCE_LAPSED, lapsed.changes.first().kind)

        var again = lapsed
        repeat(AdaptivePolicy.SLOW_AFTER - 1) {
            now += day
            again = race(again, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        }
        assertEquals(SourceHealthStatus.HEALTHY, again.status("Kugou"))

        now += day
        again = race(again, useful = setOf("LRCLIB", "Genius", "NetEase"), now = now)
        assertEquals(SourceHealthStatus.SLOWED, again.status("Kugou"))
    }

    @Test
    fun `a pin lasts three weeks and then Inami judges the source again`() {
        var state = race(AdaptiveState(), useful = setOf("LRCLIB"), now = 1_000L)
        state = AdaptivePolicy.restore(state, "lyrics:Kugou", keepOn = true, nowMs = 2_000L)
        assertTrue(state.sources.getValue("lyrics:Kugou").pinned)

        val lapsed = AdaptivePolicy.lapsed(state, 2_000L + AdaptivePolicy.VERDICT_LIFETIME_MS)

        assertTrue(!lapsed.sources.getValue("lyrics:Kugou").pinned)
        assertEquals(SourceHealthStatus.HEALTHY, lapsed.status("Kugou"))
        assertEquals(AdaptiveChangeKind.SOURCE_LAPSED, lapsed.changes.first().kind)
    }

    @Test
    fun `a learned stream tuning lapses and waits for fresh evidence`() {
        val now = 5_000L
        val state = AdaptiveState(tuning = AdaptiveTuning(earlyStreamPreload = true, earlyStreamPreloadSinceMs = now))
        assertTrue(AdaptivePolicy.lapsed(state, now + 1) === state)

        val lapsed = AdaptivePolicy.lapsed(state, now + AdaptivePolicy.VERDICT_LIFETIME_MS)

        assertTrue(!lapsed.tuning.earlyStreamPreload)
        assertEquals(0L, lapsed.tuning.earlyStreamPreloadSinceMs)
        assertTrue(
            AdaptivePolicy.declined(lapsed, AdaptivePolicy.FAST_STREAM_STARTS, now + AdaptivePolicy.VERDICT_LIFETIME_MS),
        )
        assertEquals(AdaptiveChangeKind.TUNING_LAPSED, lapsed.changes.first().kind)
    }

    @Test
    fun `bedtime clusters evening starts over several nights and ignores daytime`() {
        val starts = listOf(
            AdaptivePolicy.BedtimeStart(100, 23 * 60 + 20),
            AdaptivePolicy.BedtimeStart(101, 23 * 60 + 45),
            AdaptivePolicy.BedtimeStart(102, 23 * 60 + 50),
            AdaptivePolicy.BedtimeStart(103, 23 * 60 + 30),
            AdaptivePolicy.BedtimeStart(104, 10),
            AdaptivePolicy.BedtimeStart(105, 14 * 60),
        )
        assertEquals(23 * 60 + 45, AdaptivePolicy.bedtimeMinutes(starts))
    }

    @Test
    fun `scattered sleep timers suggest nothing`() {
        assertNull(
            AdaptivePolicy.bedtimeMinutes(
                listOf(
                    AdaptivePolicy.BedtimeStart(1, 20 * 60),
                    AdaptivePolicy.BedtimeStart(2, 22 * 60 + 30),
                    AdaptivePolicy.BedtimeStart(3, 2 * 60),
                ),
            ),
        )
        assertNull(
            AdaptivePolicy.bedtimeMinutes(
                listOf(
                    AdaptivePolicy.BedtimeStart(1, 23 * 60),
                    AdaptivePolicy.BedtimeStart(1, 23 * 60 + 10),
                ),
            ),
        )
    }

    @Test
    fun `one night of early sleep timers is not a bedtime`() {
        val starts = (0..5).map { AdaptivePolicy.BedtimeStart(100, 23 * 60 + it * 10) }
        assertNull(AdaptivePolicy.bedtimeMinutes(starts))
    }

    @Test
    fun `slow online starts need enough loads over several days`() {
        assertNull(AdaptivePolicy.slowStreamStartMs(loads = 23, totalMs = 69_000, days = 4))
        assertNull(AdaptivePolicy.slowStreamStartMs(loads = 24, totalMs = 24_000, days = 4))
        assertNull(AdaptivePolicy.slowStreamStartMs(loads = 30, totalMs = 90_000, days = 2))
        assertEquals(3_000L, AdaptivePolicy.slowStreamStartMs(loads = 24, totalMs = 72_000, days = 3))
    }

    @Test
    fun `ambience default needs a clear favourite sound`() {
        val starts = mapOf(AmbienceSound.OCEAN.name to 9L, AmbienceSound.RAIN.name to 3L)
        assertNull(AdaptivePolicy.ambienceSuggestion(AmbienceSound.OCEAN, starts))
        assertNull(
            AdaptivePolicy.ambienceSuggestion(
                AmbienceSound.RAIN,
                mapOf(AmbienceSound.OCEAN.name to 7L, AmbienceSound.RAIN.name to 8L),
            ),
        )

        val offered = AdaptivePolicy.ambienceSuggestion(AmbienceSound.RAIN, starts)

        assertEquals(AdaptiveSuggestionKind.AMBIENCE_SOUND, offered?.kind)
        assertEquals(AmbienceSound.OCEAN.ordinal, offered!!.value)
    }

    @Test
    fun `shortcuts keep sections opened often, most first`() {
        val opens = mapOf("Theme" to 2L, "Lyrics" to 9L, "Playback" to 4L)
        assertEquals(listOf("Lyrics", "Playback"), AdaptivePolicy.shortcuts(opens))
    }

    private fun streamRace(
        state: AdaptiveState,
        useful: Set<String>,
        failed: Set<String>,
        now: Long = 0L,
    ) = AdaptivePolicy.applyRace(
        state,
        StreamFallbackSource.AREA,
        (useful + failed).associateWith {
            if (it in useful) SourceOutcome.USEFUL else SourceOutcome.FAILED
        },
        now,
    )

    @Test
    fun `a stream fallback that keeps failing is slowed sooner than a lookup source`() {
        var now = day
        var state = streamRace(AdaptiveState(), setOf(StreamFallbackSource.YOUTUBE), emptySet(), now)
        repeat(AdaptivePolicy.STREAM_SLOW_AFTER - 1) {
            now += day
            state = streamRace(state, setOf(StreamFallbackSource.YOUTUBE), setOf(StreamFallbackSource.INVIDIOUS), now)
        }
        assertEquals(SourceHealthStatus.HEALTHY, state.sources.getValue("stream:Invidious").status)

        now += day
        state = streamRace(state, setOf(StreamFallbackSource.YOUTUBE), setOf(StreamFallbackSource.INVIDIOUS), now)

        assertEquals(SourceHealthStatus.SLOWED, state.sources.getValue("stream:Invidious").status)
        assertTrue(state.changes.first().detail.contains("1 s"))
        assertTrue(state.changes.first().detail.contains("fallback"))
    }

    @Test
    fun `a slowed stream fallback sits out after more failures and retries a week later`() {
        var now = day
        var state = streamRace(AdaptiveState(), setOf(StreamFallbackSource.YOUTUBE), emptySet(), now)
        repeat(AdaptivePolicy.STREAM_SLOW_AFTER + AdaptivePolicy.STREAM_OFF_AFTER_SLOWED_ATTEMPTS) {
            now += day
            state = streamRace(state, setOf(StreamFallbackSource.YOUTUBE), setOf(StreamFallbackSource.INVIDIOUS), now)
        }
        assertEquals(SourceHealthStatus.OFF, state.sources.getValue("stream:Invidious").status)
        val offAt = state.sources.getValue("stream:Invidious").statusSinceMs

        state = AdaptivePolicy.retryDue(state, offAt + AdaptivePolicy.RETRY_AFTER_MS)

        assertEquals(SourceHealthStatus.SLOWED, state.sources.getValue("stream:Invidious").status)
        assertEquals(AdaptiveChangeKind.SOURCE_RETRY, state.changes.first().kind)
    }

    @Test
    fun `a slowed stream fallback that plays again recovers`() {
        var now = day
        var state = streamRace(AdaptiveState(), setOf(StreamFallbackSource.YOUTUBE), emptySet(), now)
        repeat(AdaptivePolicy.STREAM_SLOW_AFTER) {
            now += day
            state = streamRace(state, setOf(StreamFallbackSource.YOUTUBE), setOf(StreamFallbackSource.INVIDIOUS), now)
        }
        assertEquals(SourceHealthStatus.SLOWED, state.sources.getValue("stream:Invidious").status)

        repeat(AdaptivePolicy.RECOVER_USEFUL) {
            now += day
            state = streamRace(
                state,
                setOf(StreamFallbackSource.YOUTUBE, StreamFallbackSource.INVIDIOUS),
                emptySet(),
                now,
            )
        }

        assertEquals(SourceHealthStatus.HEALTHY, state.sources.getValue("stream:Invidious").status)
    }

    @Test
    fun `a stream area never slows every fallback`() {
        var state = AdaptiveState()
        var now = 0L
        repeat(60) {
            now += day
            state = streamRace(
                state,
                emptySet(),
                setOf(StreamFallbackSource.YOUTUBE, StreamFallbackSource.INVIDIOUS),
                now,
            )
        }
        assertTrue(state.sources.values.any { it.status == SourceHealthStatus.HEALTHY })
    }

    @Test
    fun `stream races nobody answers never judge a fallback`() {
        var state = AdaptiveState()
        repeat(40) {
            state = AdaptivePolicy.applyRace(
                state,
                StreamFallbackSource.AREA,
                mapOf(StreamFallbackSource.INVIDIOUS to SourceOutcome.EMPTY),
                it.toLong(),
            )
        }
        assertTrue(state.changes.isEmpty())
        assertTrue(state.sources.values.all { it.status == SourceHealthStatus.HEALTHY })
    }
}
