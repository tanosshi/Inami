package com.tanos.inami.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SmartShuffleDiagnosticsTest {
    @Test
    fun `plan diagnostic contains only compact aggregate fields`() {
        val message = SmartShufflePlanDiagnostic(
            queueGeneration = 8,
            scope = "MIXED_QUEUE",
            queueSize = 24,
            candidateCount = 20,
            availableSignals = setOf("GENRE", "ARTIST"),
            planningTimeMs = 17,
            selectedQueueIndex = 6,
            selectionReasons = setOf("TRANSITION", "GENRE"),
            replanReason = "LOW_WATER",
        ).redactedMessage()

        assertEquals(
            "plan generation=8 scope=MIXED_QUEUE queue=24 candidates=20 " +
                "signals=ARTIST,GENRE durationMs=17 selectedIndex=6 reasons=GENRE,TRANSITION replan=LOW_WATER",
            message,
        )
        assertFalse(message.contains("content://"))
        assertFalse(message.contains("https://"))
    }

    @Test
    fun `fallback diagnostic excludes media identity`() {
        val message = SmartShuffleFallbackDiagnostic(
            queueGeneration = 3,
            reason = "TEMPORARY",
            readinessDurationMs = 6_000,
            localSelectionTimeMs = 41,
            localAvailable = true,
        ).redactedMessage()

        assertEquals(
            "fallback generation=3 reason=TEMPORARY readinessMs=6000 localSelectionMs=41 localAvailable=true",
            message,
        )
        assertFalse(message.contains("/"))
    }
}
