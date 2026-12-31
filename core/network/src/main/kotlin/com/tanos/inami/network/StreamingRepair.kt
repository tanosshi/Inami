package com.tanos.inami.network

import kotlinx.coroutines.flow.StateFlow

/** Gets online playback going again by itself after YouTube changed something. */
interface StreamingRepair {
    val state: StateFlow<StreamingRepairState>

    /** Repairs now, even when the last automatic repair was a moment ago. */
    fun start()
}

data class StreamingRepairState(
    val step: StreamingRepairStep = StreamingRepairStep.IDLE,
    /** False for an update that was simply due; no song had failed. */
    val afterFailures: Boolean = true,
    /** 0..1 while downloading, null when unknown. */
    val progress: Float? = null,
    /** Why a repair could not start, when that is something the user can change. */
    val message: String? = null,
)

enum class StreamingRepairStep(val running: Boolean) {
    IDLE(running = false),
    CHECKING(running = true),
    DOWNLOADING(running = true),
    INSTALLING(running = true),
    TESTING(running = true),
    FIXED(running = false),
    FAILED(running = false),
}
