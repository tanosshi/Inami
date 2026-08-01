package com.tanos.inami.playback

import android.util.Log

internal data class SmartShufflePlanDiagnostic(
    val queueGeneration: Long,
    val scope: String,
    val queueSize: Int,
    val candidateCount: Int,
    val availableSignals: Set<String>,
    val planningTimeMs: Long,
    val selectedQueueIndex: Int?,
    val selectionReasons: Set<String>,
    val replanReason: String,
) {
    fun redactedMessage(): String = buildString {
        append("plan generation=").append(queueGeneration)
        append(" scope=").append(scope)
        append(" queue=").append(queueSize)
        append(" candidates=").append(candidateCount)
        append(" signals=").append(availableSignals.sorted().joinToString(","))
        append(" durationMs=").append(planningTimeMs)
        append(" selectedIndex=").append(selectedQueueIndex ?: -1)
        append(" reasons=").append(selectionReasons.sorted().joinToString(","))
        append(" replan=").append(replanReason)
    }
}

internal data class SmartShuffleFallbackDiagnostic(
    val queueGeneration: Long,
    val reason: String,
    val readinessDurationMs: Long,
    val localSelectionTimeMs: Long,
    val localAvailable: Boolean,
) {
    fun redactedMessage(): String = buildString {
        append("fallback generation=").append(queueGeneration)
        append(" reason=").append(reason)
        append(" readinessMs=").append(readinessDurationMs)
        append(" localSelectionMs=").append(localSelectionTimeMs)
        append(" localAvailable=").append(localAvailable)
    }
}

internal object SmartShuffleDiagnostics {
    fun recordPlan(event: SmartShufflePlanDiagnostic) {
        Log.d(TAG, event.redactedMessage())
    }

    fun recordFallback(event: SmartShuffleFallbackDiagnostic) {
        Log.d(TAG, event.redactedMessage())
    }

    private const val TAG = "SmartShuffle"
}
