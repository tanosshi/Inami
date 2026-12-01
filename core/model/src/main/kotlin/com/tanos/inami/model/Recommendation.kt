package com.tanos.inami.model

enum class BoredSignal {
    NONE,

    /** A run of early skips, either inside the sliding window or a rage run. */
    CONSECUTIVE_SKIPS,
}
