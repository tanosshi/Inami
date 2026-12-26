package com.tanos.inami.playback.controller

/**
 * How often a stream that breaks while playing may ask for a new address. Each source can refuse in turn within
 * moments, so the first tries follow each other at once; later ones keep a distance. Reaching playback does not
 * refill the budget by itself: a refused address often plays its first seconds before it stops again.
 */
internal class RecoveryBudget {
    private var mediaId: String? = null
    private var used = 0
    private var lastAtMs = 0L

    fun take(mediaId: String, limit: Int, playedWellMs: Long, nowMs: Long): Boolean {
        if (mediaId != this.mediaId || playedWellMs >= HEALTHY_RESET_MS) {
            this.mediaId = mediaId
            used = 0
        }
        if (used >= limit) return false
        if (used >= UNSPACED_TRIES && nowMs - lastAtMs < MIN_GAP_MS) return false
        used++
        lastAtMs = nowMs
        return true
    }

    fun forgetUnless(mediaId: String?) {
        if (mediaId != this.mediaId) reset()
    }

    fun reset() {
        mediaId = null
        used = 0
    }

    private companion object {
        const val UNSPACED_TRIES = 3
        const val MIN_GAP_MS = 2_000L
        const val HEALTHY_RESET_MS = 30_000L
    }
}
