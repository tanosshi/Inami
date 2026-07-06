package com.tanos.inami.data.impl

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.data.internal.changedSettingKeys
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.TelemetryCounterEntity
import com.tanos.inami.database.TelemetryDao
import dagger.Lazy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class TelemetryRepositoryImpl @Inject constructor(
    private val dao: TelemetryDao,
    private val playStatsDao: PlayStatsDao,
    private val songDao: SongDao,
    private val settingsRepository: Lazy<SettingsRepository>,
    private val settingsDataStore: Lazy<SettingsDataStore>,
    @ApplicationScope private val scope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : TelemetryRepository {

    private val buffer = ConcurrentHashMap<Pair<String, String>, Long>()
    private val flushScheduled = AtomicBoolean(false)

    @Volatile
    private var enabled = true

    init {
        scope.launch {
            settingsRepository.get().observeSettings().map { it.telemetryEnabled }.collect { enabled = it }
        }
        // "Most changed setting": one collector diffing raw preference snapshots — every
        // mutated key bumps settingChange/<key>, with zero per-setter instrumentation.
        scope.launch(ioDispatcher) {
            var previous: Map<String, Any?>? = null
            settingsDataStore.get().rawPreferences.collect { prefs ->
                val snapshot = prefs.asMap().entries.associate { it.key.name to it.value }
                previous?.let { old ->
                    changedSettingKeys(old, snapshot).forEach { key -> record("settingChange", key) }
                }
                previous = snapshot
            }
        }
    }

    override fun record(category: String, key: String, delta: Long) {
        if (!enabled) return
        buffer.merge(category to key, delta, Long::plus)
        scheduleFlush()
    }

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

    private suspend fun flush() {
        if (buffer.isEmpty()) return
        val snapshot = buffer.keys.toList().mapNotNull { key ->
            buffer.remove(key)?.let { TelemetryCounterEntity(key.first, key.second, it) }
        }
        if (snapshot.isEmpty()) return
        runCatching { dao.incrementAll(snapshot) }
    }

    override suspend fun rawReport(): String = withContext(ioDispatcher) {
        flush()
        val counters = dao.all()
        buildString {
            appendLine("== Inami local telemetry ==")
            appendLine("All data below lives only on this device.")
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
            appendLine("Hours listened (since telemetry): ${"%.1f".format(listenMs / 3_600_000f)}")
            val activeSongs = runCatching { songDao.activeCount() }.getOrDefault(0)
            val touched = counters.count { it.category == "fullPlay" || it.category == "skip15" }
            appendLine("Songs never touched: ~${(activeSongs - touched).coerceAtLeast(0)} of $activeSongs")
            counters.filter { it.category == "playlistOpen" }
                .sortedByDescending { it.value }
                .let { opens ->
                    opens.firstOrNull()?.let { appendLine("Most opened playlist: ${it.key} (${it.value}×)") }
                    opens.lastOrNull()?.takeIf { opens.size > 1 }
                        ?.let { appendLine("Least opened playlist: ${it.key} (${it.value}×)") }
                }
            counters.filter { it.category == "artistView" }.maxByOrNull { it.value }
                ?.let { appendLine("Most viewed artist: ${it.key} (${it.value}×)") }
            counters.filter { it.category == "pageOpen" }.maxByOrNull { it.value }
                ?.let { appendLine("Most opened page: ${it.key} (${it.value}×)") }
            counters.filter { it.category == "settingChange" }.maxByOrNull { it.value }
                ?.let { appendLine("Most changed setting: ${it.key} (${it.value}×)") }
            counters.filter { it.category == "settingsSection" }.maxByOrNull { it.value }
                ?.let { appendLine("Most opened settings section: ${it.key} (${it.value}×)") }
            counters.filter { it.category == "tabMs" }.maxByOrNull { it.value }
                ?.let { appendLine("Most used tab: ${it.key} (${"%.1f".format(it.value / 3_600_000f)} h)") }
            counters.firstOrNull { it.category == "wait" && it.key == "searchMs" }
                ?.let { appendLine("Total online search wait: ${it.value / 1000}s") }
            counters.firstOrNull { it.category == "wait" && it.key == "bufferMs" }
                ?.let { appendLine("Total stream buffering wait: ${it.value / 1000}s") }
            appendLine()
            appendLine("-- Raw counters (${counters.size}) --")
            if (counters.isEmpty()) appendLine("(empty)")
            counters.forEach { appendLine("${it.category}/${it.key} = ${it.value}") }
        }
    }

    override suspend fun reset() = withContext(ioDispatcher) {
        buffer.clear()
        dao.clear()
    }

    private companion object {
        const val FLUSH_DELAY_MS = 5_000L
    }
}
