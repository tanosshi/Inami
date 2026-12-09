package com.tanos.inami.externalaudio

/**
 * Claim order for a stream. Playback and capture interfaces go first; AudioControl goes last because
 * releasing it tears down Android's whole USB card. Interfaces the device does not expose are dropped.
 */
internal object UsbClaimPlan {
    fun order(
        present: Set<Int>,
        playback: List<Int>,
        implicit: List<Int>,
        controls: List<Int>,
    ): IntArray = (playback + implicit + controls)
        .filter(present::contains)
        .distinct()
        .toIntArray()
}
