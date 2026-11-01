package com.tanos.inami.common.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One HUD window: frames the app actually drew, so an idle screen reads 0 fps. */
data class PerfHudSample(
    val fps: Int = 0,
    val jankPercent: Int = 0,
    val worstFrameMs: Float = 0f,
    val averageFrameMs: Float = 0f,
    val heapMb: Int = 0,
    val heapMaxMb: Int = 0,
    val nativeMb: Int = 0,
    val screen: String = "",
)

/** Live frame and memory numbers for the testers overlay. Frames are only aggregated while [visible] is true. */
object PerfHud {
    private val _visible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    private val _sample = MutableStateFlow(PerfHudSample())
    val sample: StateFlow<PerfHudSample> = _sample.asStateFlow()

    internal val collecting: Boolean get() = _visible.value

    fun setVisible(visible: Boolean) {
        if (_visible.value == visible) return
        _visible.value = visible
        if (!visible) _sample.value = PerfHudSample()
        if (PerfDiagnostics.enabled) PerfActivityMonitor.hudVisibilityChanged()
    }

    internal fun publish(sample: PerfHudSample) {
        if (_visible.value) _sample.value = sample
    }
}
