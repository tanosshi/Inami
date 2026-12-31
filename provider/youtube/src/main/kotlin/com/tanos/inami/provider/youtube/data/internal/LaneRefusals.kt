package com.tanos.inami.provider.youtube.data.internal

import android.util.Log
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Which source served which address, and which sources sit out because playback refused what they handed out: one
 * song for half an hour, or every song for a while once several in a row were refused.
 */
internal class LaneRefusals(private val now: () -> Long = System::currentTimeMillis) {
    private val refusedUntil = ConcurrentHashMap<String, Map<ResolveLane, Long>>()
    private val recent = ConcurrentHashMap<ResolveLane, List<Long>>()
    private val benchedUntil = ConcurrentHashMap<ResolveLane, Long>()
    private val servedBy: MutableMap<String, ResolveLane> = Collections.synchronizedMap(
        object : LinkedHashMap<String, ResolveLane>(ADDRESS_MEMORY, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ResolveLane>) = size > ADDRESS_MEMORY
        },
    )

    fun served(url: String, lane: ResolveLane) {
        servedBy[url] = lane
    }

    fun laneOf(url: String): ResolveLane? = servedBy[url]

    fun isRefused(page: String, lane: ResolveLane): Boolean {
        val at = now()
        return (benchedUntil[lane] ?: 0L) > at || (refusedUntil[page]?.get(lane) ?: 0L) > at
    }

    fun refuse(pages: Collection<String>, lane: ResolveLane) {
        val at = now()
        refusedUntil.values.removeIf { lanes -> lanes.values.all { it <= at } }
        pages.toSet().forEach { page ->
            refusedUntil.merge(page, mapOf(lane to at + REFUSED_MS)) { old, new -> old + new }
        }
        benchIfRefusedEverywhere(lane, at)
    }

    fun reset() {
        refusedUntil.clear()
        recent.clear()
        benchedUntil.clear()
    }

    private fun benchIfRefusedEverywhere(lane: ResolveLane, at: Long) {
        val refusals = recent.merge(lane, listOf(at)) { old, new -> old.filter { at - it < REFUSAL_SPAN_MS } + new }.orEmpty()
        if (refusals.size < REFUSALS_TO_BENCH) return
        recent.remove(lane)
        benchedUntil[lane] = at + BENCHED_MS
        Log.i(TAG, "${lane.name} refused ${refusals.size} songs in a row; benched for ${BENCHED_MS / 60_000} min")
    }

    private companion object {
        const val TAG = "LaneRefusals"
        const val ADDRESS_MEMORY = 256
        const val REFUSED_MS = 30 * 60_000L
        const val REFUSAL_SPAN_MS = 10 * 60_000L
        const val REFUSALS_TO_BENCH = 2
        const val BENCHED_MS = 20 * 60_000L
    }
}
