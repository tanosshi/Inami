package com.tanos.inami.common.diagnostics

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class QueryShapeStats(
    val sql: String,
    val count: Int,
    val totalMs: Double,
    val maxMs: Double,
    val mainThreadCount: Int,
    val rows: Long,
) {
    val averageMs: Double get() = if (count == 0) 0.0 else totalMs / count
}

data class QueryProfilerTotals(val queries: Long, val totalMs: Double, val mainThreadQueries: Long, val slowQueries: Long)

/**
 * Times every Room read (query to cursor close) and write transaction while [PerfDiagnostics] is on, grouped by SQL
 * shape. Slow ones and any on the main thread are logged as `slow_query` / `main_thread_query` / `slow_tx`.
 */
object DbQueryProfiler {
    private const val SLOW_QUERY_NS = 16_000_000L
    private const val SLOW_TX_NS = 50_000_000L
    private const val MAX_SHAPES = 400
    private const val MAX_SHAPE_CACHE = 2_000
    private const val MAX_SQL = 240

    private class Accumulator {
        val count = AtomicInteger()
        val totalNs = AtomicLong()
        val maxNs = AtomicLong()
        val main = AtomicInteger()
        val rows = AtomicLong()
    }

    private val shapes = ConcurrentHashMap<String, Accumulator>()
    private val shapeCache = ConcurrentHashMap<String, String>()
    private val queries = AtomicLong()
    private val totalNs = AtomicLong()
    private val mainQueries = AtomicLong()
    private val slowQueries = AtomicLong()
    private val inList = Regex("""\(\s*\?(\s*,\s*\?)+\s*\)""")
    private val spaces = Regex("""\s+""")

    fun recordQuery(sql: String, elapsedNs: Long, rows: Int, onMainThread: Boolean) {
        val shape = shapeOf(sql)
        queries.incrementAndGet()
        totalNs.addAndGet(elapsedNs)
        if (onMainThread) mainQueries.incrementAndGet()
        val accumulator = shapes[shape] ?: if (shapes.size < MAX_SHAPES) shapes.getOrPut(shape, ::Accumulator) else null
        accumulator?.apply {
            count.incrementAndGet()
            this.totalNs.addAndGet(elapsedNs)
            maxNs.accumulateAndGet(elapsedNs, ::maxOf)
            if (onMainThread) main.incrementAndGet()
            this.rows.addAndGet(rows.toLong())
        }
        val slow = elapsedNs >= SLOW_QUERY_NS
        if (slow) slowQueries.incrementAndGet()
        if (slow || onMainThread) {
            PerfDiagnostics.event(if (onMainThread) "main_thread_query" else "slow_query") {
                "ms=${PerfDiagnostics.ms(elapsedNs)} rows=$rows thread=${PerfDiagnostics.quote(Thread.currentThread().name)} " +
                    "screen=${PerfDiagnostics.quote(PerfDiagnostics.currentScreen)} sql=${PerfDiagnostics.quote(shape)}"
            }
        }
    }

    fun recordTransaction(elapsedNs: Long, onMainThread: Boolean) {
        if (elapsedNs < SLOW_TX_NS && !onMainThread) return
        PerfDiagnostics.event("slow_tx") {
            "ms=${PerfDiagnostics.ms(elapsedNs)} main=$onMainThread thread=${PerfDiagnostics.quote(Thread.currentThread().name)} " +
                "screen=${PerfDiagnostics.quote(PerfDiagnostics.currentScreen)}"
        }
    }

    fun snapshot(limit: Int = 25): List<QueryShapeStats> = shapes.entries
        .map { (sql, a) ->
            QueryShapeStats(
                sql = sql,
                count = a.count.get(),
                totalMs = a.totalNs.get() / 1_000_000.0,
                maxMs = a.maxNs.get() / 1_000_000.0,
                mainThreadCount = a.main.get(),
                rows = a.rows.get(),
            )
        }
        .sortedByDescending { it.totalMs }
        .take(limit)

    fun totals(): QueryProfilerTotals =
        QueryProfilerTotals(queries.get(), totalNs.get() / 1_000_000.0, mainQueries.get(), slowQueries.get())

    fun reset() {
        shapes.clear()
        queries.set(0)
        totalNs.set(0)
        mainQueries.set(0)
        slowQueries.set(0)
    }

    private fun shapeOf(sql: String): String {
        shapeCache[sql]?.let { return it }
        val shape = sql.replace(inList, "(?…)").replace(spaces, " ").trim().take(MAX_SQL)
        if (shapeCache.size < MAX_SHAPE_CACHE) shapeCache[sql] = shape
        return shape
    }
}
