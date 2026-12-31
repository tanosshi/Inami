package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** When yt-dlp updates itself. [DAILY] and [WEEKLY] also update as soon as songs keep failing. */
@Serializable
enum class YtDlpAutoUpdate(private val everyDays: Int?) {
    OFF(null),
    AFTER_FAILURES(null),
    DAILY(1),
    WEEKLY(7),
    ;

    val afterFailures: Boolean get() = this != OFF

    /** A [lastCheckMs] in the future means the clock was turned back; waiting for it could take years. */
    fun isDue(lastCheckMs: Long, nowMs: Long): Boolean {
        val days = everyDays ?: return false
        return nowMs - lastCheckMs !in 0 until days * DAY_MS
    }

    private companion object {
        const val DAY_MS = 24 * 60 * 60_000L
    }
}
