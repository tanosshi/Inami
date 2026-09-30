package com.tanos.inami.remote.sync

/** Authoritative playback position reported by the host. A duration of 0 or less means unknown. */
data class RemotePositionSnapshot(
    val positionMs: Long,
    val durationMs: Long,
    val isPlaying: Boolean,
    val isBuffering: Boolean = false,
)

data class RemotePositionEstimate(
    val positionMs: Long,
    val durationMs: Long,
    val isPlaying: Boolean,
    val isStale: Boolean,
)

/**
 * Local interpolation between host position updates (FOCUS §33, §137).
 *
 * The host sends position a few times per second; the UI reads [estimate] as often as it draws
 * without any network request. Every [update] snaps to the host value, which covers seek, pause,
 * buffering, track change, state change and reconnect.
 *
 * Extrapolation stops [maxExtrapolationMs] after the last authoritative update and the estimate is
 * marked stale, so a lost connection never keeps a fake clock running. [onConnectionLost] marks the
 * estimate stale immediately while still allowing that short grace window.
 *
 * Uses the local monotonic clock only: the host's clock is never compared with ours (FOCUS §113).
 * Not thread-safe; confine updates and reads to one dispatcher.
 */
class RemotePositionInterpolator(
    private val monotonicClockMs: () -> Long,
    private val maxExtrapolationMs: Long = DEFAULT_MAX_EXTRAPOLATION_MS,
) {
    init {
        require(maxExtrapolationMs >= 0) { "Maximum extrapolation must not be negative" }
    }

    private var anchor: RemotePositionSnapshot? = null
    private var anchorAtMs: Long = 0L
    private var connectionLost: Boolean = false

    fun update(snapshot: RemotePositionSnapshot) {
        anchor = snapshot.copy(positionMs = clampPosition(snapshot.positionMs, snapshot.durationMs))
        anchorAtMs = monotonicClockMs()
        connectionLost = false
    }

    fun onConnectionLost() {
        connectionLost = true
    }

    fun clear() {
        anchor = null
        connectionLost = false
    }

    fun estimate(): RemotePositionEstimate? {
        val snapshot = anchor ?: return null
        val elapsedMs = (monotonicClockMs() - anchorAtMs).coerceAtLeast(0L)
        val advancing = snapshot.isPlaying && !snapshot.isBuffering
        val advanceMs = if (advancing) elapsedMs.coerceAtMost(maxExtrapolationMs) else 0L
        return RemotePositionEstimate(
            positionMs = clampPosition(snapshot.positionMs + advanceMs, snapshot.durationMs),
            durationMs = snapshot.durationMs,
            isPlaying = snapshot.isPlaying,
            isStale = connectionLost || (advancing && elapsedMs > maxExtrapolationMs),
        )
    }

    companion object {
        const val DEFAULT_MAX_EXTRAPOLATION_MS = 5_000L
    }
}

private fun clampPosition(positionMs: Long, durationMs: Long): Long =
    if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)
