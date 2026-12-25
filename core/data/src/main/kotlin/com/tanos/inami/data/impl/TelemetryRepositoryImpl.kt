package com.tanos.inami.data.impl

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.TelemetryTotal
import com.tanos.inami.data.TelemetryRow
import com.tanos.inami.data.TelemetryHabit
import com.tanos.inami.data.StreamFullPlay
import com.tanos.inami.database.TelemetryHabitEntity
import java.time.LocalDate
import java.time.LocalDateTime
import com.tanos.inami.data.internal.TelemetryEventLog
import com.tanos.inami.data.internal.changedJsonFields
import com.tanos.inami.data.internal.changedSettingKeys
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.TelemetryCounterEntity
import com.tanos.inami.database.TelemetryDao
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

@Singleton
class TelemetryRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val dao: TelemetryDao,
    private val playStatsDao: PlayStatsDao,
    private val songDao: SongDao,
    private val settingsRepository: Provider<SettingsRepository>,
    @ApplicationScope private val scope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : TelemetryRepository {

    private class PendingCounter(var delta: Long, val firstAtMs: Long, var lastAtMs: Long)

    private data class HabitSlot(val category: String, val key: String, val day: Long, val hour: Int)

    private val habits = ConcurrentHashMap<HabitSlot, Int>()

    private val buffer = ConcurrentHashMap<Pair<String, String>, PendingCounter>()
    private val eventLog = TelemetryEventLog()
    private val flushScheduled = AtomicBoolean(false)
    private val flushMutex = Mutex()
    private var lastCompactionAtMs = 0L

    @Volatile
    private var enabled = true

    init {
        scope.launch {
            settingsRepository.get().observeSettings().map { it.telemetryEnabled }.distinctUntilChanged().collect { on ->
                enabled = on
                // Opening the app is counted before this setting is read, so anything unsaved goes when it is off.
                if (!on) flushMutex.withLock { forgetUnsaved() }
            }
        }
        // "Most changed setting": one collector diffing raw preference snapshots — every
        // mutated key bumps settingChange/<key>, with zero per-setter instrumentation.
        scope.launch(ioDispatcher) {
            var previous: Map<String, Any?>? = null
            settingsRepository.get().observeRawPreferences().collect { snapshot ->
                previous?.let { old ->
                    changedSettingKeys(old, snapshot).forEach { key ->
                        record("settingChange", key)
                        changedJsonFields(old[key], snapshot[key]).forEach { field -> record("settingField", "$key.$field") }
                    }
                }
                previous = snapshot
            }
        }
        (context.applicationContext as? Application)?.registerActivityLifecycleCallbacks(ForegroundTracker())
    }

    override fun record(category: String, key: String, delta: Long) {
        if (!enabled) return
        val now = System.currentTimeMillis()
        buffer.compute(category to key) { _, pending ->
            pending?.apply {
                this.delta += delta
                lastAtMs = now
            } ?: PendingCounter(delta, now, now)
        }
        eventLog.add(category, key, delta, now)
        if (isHabit(category, key)) {
            val local = LocalDateTime.now()
            habits.merge(HabitSlot(category, key, local.toLocalDate().toEpochDay(), local.hour), 1, Int::plus)
        }
        scheduleFlush()
    }

    private fun isHabit(category: String, key: String) =
        category == "playlistOpen" || (category == "app" && key == "foreground")

    override fun recordDuration(category: String, key: String, ms: Long) {
        if (ms <= 0) return
        record(category, key, ms)
    }

    private fun scheduleFlush() {
        if (!flushScheduled.compareAndSet(false, true)) return
        scope.launch(ioDispatcher) {
            delay(FLUSH_DELAY_MS)
            flushScheduled.set(false)
            flush()
        }
    }

    private fun flushNow() {
        scope.launch(ioDispatcher) { flush() }
    }

    private suspend fun flush() = flushMutex.withLock {
        val counters = buffer.keys.toList().mapNotNull { key ->
            buffer.remove(key)?.let { TelemetryCounterEntity(key.first, key.second, it.delta, it.firstAtMs, it.lastAtMs) }
        }
        val now = System.currentTimeMillis()
        val batch = eventLog.drain(now)
        val habitRows = habits.keys.toList().mapNotNull { slot ->
            habits.remove(slot)?.let { TelemetryHabitEntity(slot.category, slot.key, slot.day, slot.hour, it) }
        }
        if (counters.isEmpty() && batch.isEmpty && habitRows.isEmpty()) return@withLock
        runCatching { dao.flush(counters, batch.inserted, batch.updated, habitRows) }
            .onSuccess { ids -> eventLog.written(batch, ids) }
            .onFailure {
                eventLog.failed(batch)
                habitRows.forEach { row ->
                    habits.merge(HabitSlot(row.category, row.key, row.day, row.hour), row.count, Int::plus)
                }
                counters.forEach { counter ->
                    buffer.merge(counter.category to counter.key, PendingCounter(counter.value, counter.firstAtMs, counter.lastAtMs)) { newer, restored ->
                        PendingCounter(newer.delta + restored.delta, restored.firstAtMs, newer.lastAtMs)
                    }
                }
            }
        // A playback service can keep the process alive for days, so upkeep runs on a timer, not once.
        if (now - lastCompactionAtMs >= COMPACTION_INTERVAL_MS) {
            lastCompactionAtMs = now
            runCatching { dao.compactEvents(now - ROLL_UP_AFTER_MS, now - EVENT_RETENTION_MS, MAX_STORED_EVENTS) }
            runCatching {
                // Fills slots from log rows written before habits existed; slots already counted live are kept.
                dao.seedHabitsFromEvents()
                dao.deleteHabitsBefore(LocalDate.now().toEpochDay() - HABIT_RETENTION_DAYS)
            }
        }
    }

    /**
     * Foreground sessions: counts visible-app time and flushes the moment the app leaves the screen, so a
     * long flush delay never loses data to a background kill. Started late (on first injection), it seeds
     * its state from the process importance instead of the activity callbacks it missed.
     */
    private inner class ForegroundTracker : Application.ActivityLifecycleCallbacks {
        private var started = if (isProcessForeground()) 1 else 0
        private var foregroundSinceMs = if (started > 0) SystemClock.elapsedRealtime() else 0L

        override fun onActivityStarted(activity: Activity) {
            if (started++ == 0) {
                foregroundSinceMs = SystemClock.elapsedRealtime()
                record("app", "foreground")
                record("appOpenHour", "%02d".format(LocalTime.now().hour))
            }
        }

        override fun onActivityStopped(activity: Activity) {
            if (started == 0) return
            if (--started == 0) {
                if (foregroundSinceMs != 0L) {
                    recordDuration("app", "foregroundMs", SystemClock.elapsedRealtime() - foregroundSinceMs)
                }
                foregroundSinceMs = 0L
                flushNow()
            }
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit

        private fun isProcessForeground(): Boolean {
            val info = ActivityManager.RunningAppProcessInfo()
            ActivityManager.getMyMemoryState(info)
            return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        }
    }

    override suspend fun rawReport(): String = withContext(ioDispatcher) {
        flush()
        val counters = dao.all()
        val recent = dao.recentEvents(REPORT_RECENT_EVENTS)
        val perDay = dao.eventsPerDay(REPORT_DAYS)
        val eventCount = dao.eventCount()
        val occurrences = dao.eventOccurrences()
        val since = listOfNotNull(
            counters.mapNotNull { c -> c.firstAtMs.takeIf { it > 0L } }.minOrNull(),
            dao.oldestEventAtMs(),
        ).minOrNull()
        buildString {
            appendLine("== Inami local telemetry ==")
            appendLine("All data below lives only on this device.")
            appendLine("Generated: ${formatTime(System.currentTimeMillis())}")
            appendLine("Collecting since: ${since?.let(::formatTime) ?: "(unknown)"}")
            appendLine("Events logged: $occurrences in $eventCount rows (max $MAX_STORED_EVENTS rows, kept ${EVENT_RETENTION_MS / DAY_MS} days)")
            appendLine("Quick repeats and background lookups share a row; days older than $ROLL_UP_AFTER_DAYS are kept as daily totals.")
            appendLine()
            appendLine("-- Derived stats --")
            val topSongs = runCatching { playStatsDao.topSongs(3).first() }.getOrDefault(emptyList())
            appendLine("Top songs:")
            if (topSongs.isEmpty()) appendLine("  (none yet)")
            topSongs.forEachIndexed { index, row ->
                appendLine("  ${index + 1}. ${row.title} — ${row.playCount} plays")
            }
            val genres = runCatching { playStatsDao.genreHistogram().first() }.getOrDefault(emptyList())
            genres.maxByOrNull { it.playCount }?.let {
                appendLine("Most listened genre: ${it.tag} (${it.playCount} plays)")
            }
            val listenMs = counters.firstOrNull { it.category == "listen" && it.key == "totalMs" }?.value ?: 0L
            appendLine("Hours listened (since telemetry): ${hours(listenMs)}")
            counters.filter { it.category == "listen" && it.key.startsWith("source:") }
                .sortedByDescending { it.value }
                .forEach { appendLine("  ${it.key.removePrefix("source:")}: ${hours(it.value)} h") }
            counters.filter { it.category == "listenHour" }.maxByOrNull { it.value }
                ?.let { appendLine("Favourite listening hour: ${it.key}:00 (${hours(it.value)} h)") }
            counters.filter { it.category == "listenDay" }.maxByOrNull { it.value }
                ?.let { appendLine("Favourite listening day: ${it.key} (${hours(it.value)} h)") }
            val appMs = counters.firstOrNull { it.category == "app" && it.key == "foregroundMs" }?.value ?: 0L
            val opens = counters.firstOrNull { it.category == "app" && it.key == "foreground" }?.value ?: 0L
            if (opens > 0) {
                appendLine("App opened: $opens× (${hours(appMs)} h on screen, ~${appMs / opens / 1000}s per visit)")
            }
            val activeSongs = runCatching { songDao.activeCount() }.getOrDefault(0)
            val touched = counters.filter { it.category == "fullPlay" || it.category == "skip15" }
                .mapTo(HashSet()) { it.key }.size
            appendLine("Songs never touched: ~${(activeSongs - touched).coerceAtLeast(0)} of $activeSongs")
            counters.filter { it.category == "playlistOpen" }
                .sortedByDescending { it.value }
                .let { playlists ->
                    playlists.firstOrNull()?.let {
                        appendLine("Most opened playlist: ${playlistLabel(it.key)} (${it.value}×)")
                    }
                    playlists.lastOrNull()?.takeIf { playlists.size > 1 }
                        ?.let { appendLine("Least opened playlist: ${playlistLabel(it.key)} (${it.value}×)") }
                }
            appendTop(counters, "artistView", "Most viewed artist")
            appendTop(counters, "pageOpen", "Most opened page")
            appendTop(counters, "settingChange", "Most changed setting")
            appendTop(counters, "settingsSection", "Most opened settings section")
            appendTop(counters, "playerAction", "Most used player control")
            appendTop(counters, "playbackError", "Most common playback error")
            counters.filter { it.category == "tabMs" }.maxByOrNull { it.value }
                ?.let { appendLine("Most used tab: ${it.key} (${hours(it.value)} h)") }
            val searches = counters.filter { it.category == "search" }
            if (searches.isNotEmpty()) {
                appendLine("Online searches: " + searches.joinToString { "${it.key} ${it.value}" })
            }
            counters.firstOrNull { it.category == "wait" && it.key == "searchMs" }
                ?.let { appendLine("Total online search wait: ${it.value / 1000}s") }
            counters.firstOrNull { it.category == "wait" && it.key == "bufferMs" }
                ?.let { buffer ->
                    val stalls = counters.firstOrNull { it.category == "wait" && it.key == "bufferCount" }?.value
                    appendLine("Total mid-song buffering wait: ${buffer.value / 1000}s" + (stalls?.let { " over $it stalls" } ?: ""))
                }
            counters.filter { it.category == "wait" && it.key.startsWith("loadMs:") }.forEach { load ->
                val source = load.key.removePrefix("loadMs:")
                val loads = counters.firstOrNull { it.category == "wait" && it.key == "loadCount:$source" }?.value ?: 0L
                val average = if (loads > 0) " (~${load.value / loads} ms each)" else ""
                appendLine("Noticeable $source song load wait: ${load.value / 1000}s over $loads loads$average")
            }
            appendLine()
            appendLine("-- Provider hit rates (manual and automatic lookups) --")
            appendProviderRates(counters)
            appendLine()
            appendLine("-- Top 3 per category --")
            counters.groupBy { it.category }.toSortedMap().forEach { (category, rows) ->
                val top = rows.sortedByDescending { it.value }.take(3)
                appendLine("$category: " + top.joinToString { "${it.key} (${it.value})" })
            }
            appendLine()
            appendLine("-- Events per day (last $REPORT_DAYS days with data) --")
            if (perDay.isEmpty()) appendLine("(none yet)")
            perDay.forEach { appendLine("${it.day}  ${it.events} events") }
            appendLine()
            appendLine("-- Recent events (${recent.size} newest) --")
            if (recent.isEmpty()) appendLine("(empty)")
            recent.forEach { event ->
                val span = if (event.count > 1) "  ×${event.count} until ${formatTime(event.lastAtMs)}" else ""
                appendLine("${formatTime(event.atMs)}  ${event.category}/${event.key} +${event.value}$span")
            }
            appendLine()
            appendLine("-- Raw counters (${counters.size}) --")
            if (counters.isEmpty()) appendLine("(empty)")
            counters.forEach {
                val first = it.firstAtMs.takeIf { ms -> ms > 0L }?.let(::formatTime) ?: "?"
                val last = it.lastAtMs.takeIf { ms -> ms > 0L }?.let(::formatTime) ?: "?"
                appendLine("${it.category}/${it.key} = ${it.value}  [first $first, last $last]")
            }
        }
    }

    private fun StringBuilder.appendTop(counters: List<TelemetryCounterEntity>, category: String, label: String) {
        counters.filter { it.category == category }.maxByOrNull { it.value }?.let {
            appendLine("$label: ${it.key} (${it.value}×, last ${formatTime(it.lastAtMs)})")
        }
    }

    /** `<category>Provider` counters are keyed `<provider>:hit|miss`; prints each provider's share of hits. */
    private fun StringBuilder.appendProviderRates(counters: List<TelemetryCounterEntity>) {
        val providers = counters.filter { it.category.endsWith("Provider") && ':' in it.key }
        if (providers.isEmpty()) {
            appendLine("(no lookups yet)")
            return
        }
        providers.groupBy { it.category }.toSortedMap().forEach { (category, rows) ->
            appendLine("$category:")
            rows.groupBy { it.key.substringBeforeLast(':') }
                .map { (name, outcomes) ->
                    val hits = outcomes.filter { it.key.endsWith(":hit") }.sumOf { it.value }
                    Triple(name, hits, outcomes.sumOf { it.value })
                }
                .sortedByDescending { it.second }
                .forEach { (name, hits, total) ->
                    appendLine("  $name: $hits/$total hits (${hits * 100 / total.coerceAtLeast(1)}%)")
                }
        }
    }

    private suspend fun playlistLabel(key: String): String {
        val name = key.toLongOrNull()?.let { id -> runCatching { dao.playlistName(id) }.getOrNull() }
        return name?.let { "$it (#$key)" } ?: "#$key (deleted)"
    }

    private fun hours(ms: Long): String = "%.1f".format(ms / 3_600_000f)

    private fun formatTime(epochMs: Long): String =
        if (epochMs <= 0L) "?" else TIME_FORMAT.format(Instant.ofEpochMilli(epochMs))

    override suspend fun totalsSince(sinceMs: Long, categories: Set<String>): List<TelemetryTotal> =
        withContext(ioDispatcher) {
            flush()
            dao.totalsSince(sinceMs, categories.toList()).map { TelemetryTotal(it.category, it.key, it.count, it.value) }
        }

    override suspend fun totalsBetween(sinceMs: Long, untilMs: Long, categories: Set<String>): List<TelemetryTotal> =
        withContext(ioDispatcher) {
            flush()
            dao.totalsBetween(sinceMs, untilMs, categories.toList()).map { TelemetryTotal(it.category, it.key, it.count, it.value) }
        }

    override suspend fun oldestEventAtMs(): Long? = withContext(ioDispatcher) { dao.oldestEventAtMs() }

    override suspend fun timesSince(sinceMs: Long, category: String, keyPrefix: String): List<Long> =
        withContext(ioDispatcher) {
            flush()
            dao.timesSince(sinceMs, category, keyPrefix)
        }

    override suspend fun rowsSince(sinceMs: Long, category: String, keyPrefix: String): List<TelemetryRow> =
        withContext(ioDispatcher) {
            flush()
            dao.rowsSince(sinceMs, category, keyPrefix).map { TelemetryRow(it.atMs, it.key, it.count, it.value) }
        }

    override suspend fun habitsSince(sinceEpochDay: Long, categories: Set<String>): List<TelemetryHabit> =
        withContext(ioDispatcher) {
            flush()
            dao.habitsSince(sinceEpochDay, categories.toList()).map {
                TelemetryHabit(it.category, it.key, it.day, it.hour, it.count)
            }
        }

    override suspend fun streamFullPlaysSince(sinceMs: Long): List<StreamFullPlay> = withContext(ioDispatcher) {
        dao.streamFullPlaysSince(sinceMs / 1000L).map {
            StreamFullPlay(it.songId, it.title, it.artist, it.album, it.durationMs, it.mediaUri, it.playedAtSec * 1000L)
        }
    }

    override suspend fun reset() = withContext(ioDispatcher) {
        flushMutex.withLock {
            forgetUnsaved()
            dao.clear()
        }
    }

    private fun forgetUnsaved() {
        buffer.clear()
        habits.clear()
        eventLog.clear()
    }

    private companion object {
        /** Nothing reads telemetry live, so writes batch for a while; leaving the screen flushes at once. */
        const val FLUSH_DELAY_MS = 30_000L
        const val MAX_STORED_EVENTS = 20_000
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val ROLL_UP_AFTER_DAYS = 14
        const val ROLL_UP_AFTER_MS = ROLL_UP_AFTER_DAYS * DAY_MS
        const val EVENT_RETENTION_MS = 365 * DAY_MS
        const val COMPACTION_INTERVAL_MS = 6 * 60 * 60 * 1000L
        const val HABIT_RETENTION_DAYS = 180L
        const val REPORT_RECENT_EVENTS = 300
        const val REPORT_DAYS = 14
        val TIME_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
    }
}
