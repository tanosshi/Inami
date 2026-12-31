package com.tanos.inami.provider.soulseek.network.soulseek

import java.util.concurrent.TimeUnit

/** What each person downloaded in the last day. The count of a person starts again a day after their first file. */
internal class DailyBytes(private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private class Count(val sinceMs: Long, val bytes: Long)

    private val counts = HashMap<String, Count>()

    @Synchronized
    fun of(peer: String): Long {
        val now = nowMs()
        counts.values.removeAll { now - it.sinceMs >= DAY_MS }
        return counts[peer.lowercase()]?.bytes ?: 0L
    }

    @Synchronized
    fun add(peer: String, bytes: Long) {
        val before = of(peer)
        val key = peer.lowercase()
        counts[key] = Count(counts[key]?.sinceMs ?: nowMs(), before + bytes)
    }

    private companion object {
        val DAY_MS = TimeUnit.DAYS.toMillis(1)
    }
}
