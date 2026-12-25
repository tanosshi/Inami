package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** How much of what came from the internet may stay on the phone; what was used longest ago goes first. */
@Serializable
data class CacheLimits(
    val coversMb: Int = 250,
    val streamsMb: Int = 512,
) {
    val coverBytes: Long get() = coversMb.toBytes()
    val streamBytes: Long get() = streamsMb.toBytes()

    private fun Int.toBytes(): Long = if (this == NO_LIMIT) NO_LIMIT_BYTES else this * 1024L * 1024L

    companion object {
        const val NO_LIMIT = 0

        /** Far above any phone, and still safe to add to. */
        const val NO_LIMIT_BYTES = Long.MAX_VALUE / 4
        val COVER_STEPS = listOf(100, 250, 500, 1_024, 2_048, NO_LIMIT)
        val STREAM_STEPS = listOf(256, 512, 1_024, 2_048, 4_096, 8_192, NO_LIMIT)
    }
}
