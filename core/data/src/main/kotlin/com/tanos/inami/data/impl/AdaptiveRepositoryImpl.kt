package com.tanos.inami.data.impl

import android.content.Context
import android.util.AtomicFile
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.AdaptiveRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.TelemetryTotal
import com.tanos.inami.data.TelemetryRow
import com.tanos.inami.data.StreamFullPlay
import com.tanos.inami.data.StreamCacheWarmer
import com.tanos.inami.data.work.StreamCacheWarmWorker
import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.database.TelemetryDao
import com.tanos.inami.model.CacheWarmReport
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.WeeklyHabit
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import dagger.Lazy
import java.time.LocalDate
import java.time.LocalDateTime
import com.tanos.inami.data.internal.AdaptivePolicy
import com.tanos.inami.data.internal.AdaptivePolicy.withChanges
import com.tanos.inami.model.AdaptiveChangeKind
import com.tanos.inami.model.AdaptiveState
import com.tanos.inami.model.AdaptiveSuggestion
import com.tanos.inami.model.AdaptiveSuggestionKind
import com.tanos.inami.model.AmbienceSound
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

@Singleton
internal class AdaptiveRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val telemetry: Provider<TelemetryRepository>,
    private val settingsRepository: Provider<SettingsRepository>,
    private val telemetryDao: Provider<TelemetryDao>,
    private val cacheWarmer: Provider<StreamCacheWarmer>,
    private val workManager: Lazy<WorkManager>,
    @ApplicationScope private val scope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : AdaptiveRepository {

    private val _state = MutableStateFlow(AdaptiveState(healthVersion = AdaptiveState.HEALTH_VERSION))
    override val state: StateFlow<AdaptiveState> = _state.asStateFlow()

    private val loaded = CompletableDeferred<Unit>()
    private val mutex = Mutex()
    private val saveScheduled = AtomicBoolean(false)
    private val evaluating = AtomicBoolean(false)
    private val file by lazy { AtomicFile(File(context.filesDir, FILE_NAME)) }

    @Volatile
    private var warmWorkWanted: Boolean? = null

    init {
        scope.launch(ioDispatcher) {
            load()?.let { restored ->
                val migrated = AdaptivePolicy.migratedHealth(restored, now())
                _state.value = migrated
                if (migrated !== restored) save(migrated)
            }
            loaded.complete(Unit)
            syncWarmWork(_state.value)
            delay(STARTUP_EVALUATE_DELAY_MS)
            evaluateIfStale(STALE_AFTER_MS)
        }
    }

    override fun status(area: String, source: String): SourceHealthStatus {
        val current = _state.value
        if (!current.enabled) return SourceHealthStatus.HEALTHY
        return current.sources[AdaptivePolicy.key(area, source)]?.status ?: SourceHealthStatus.HEALTHY
    }

    override fun reportRace(area: String, outcomes: Map<String, SourceOutcome>) {
        if (outcomes.isEmpty() || !_state.value.enabled) return
        scope.launch(ioDispatcher) {
            update { current -> if (current.enabled) AdaptivePolicy.applyRace(current, area, outcomes, now()) else current }
        }
    }

    override fun refreshSoon() {
        scope.launch(ioDispatcher) { evaluateIfStale(REFRESH_STALE_AFTER_MS) }
    }

    override suspend fun setEnabled(enabled: Boolean) {
        update { it.copy(enabled = enabled) }
        if (enabled) evaluateIfStale(0L)
    }

    override suspend fun revert(changeId: String) {
        val change = _state.value.changes.firstOrNull { it.id == changeId && it.revertible } ?: return
        when (change.kind) {
            AdaptiveChangeKind.SOURCE_SLOWED, AdaptiveChangeKind.SOURCE_OFF, AdaptiveChangeKind.SOURCE_RETRY ->
                update { AdaptivePolicy.restore(it, change.subject, keepOn = false, nowMs = now()) }
            AdaptiveChangeKind.FAST_STREAM_STARTS -> update {
                it.copy(
                    tuning = it.tuning.copy(earlyStreamPreload = false, earlyStreamPreloadSinceMs = 0L),
                    declinedUntil = it.declinedUntil + (AdaptivePolicy.FAST_STREAM_STARTS to now() + AdaptivePolicy.DECLINE_FOR_MS),
                ).markReverted(changeId)
            }
            AdaptiveChangeKind.STREAM_CACHE_WARMING -> update {
                it.copy(
                    tuning = it.tuning.copy(warmStreamCache = false, warmStreamCacheSinceMs = 0L),
                    declinedUntil = it.declinedUntil + (AdaptivePolicy.STREAM_CACHE_WARMING to now() + AdaptivePolicy.DECLINE_FOR_MS),
                ).markReverted(changeId)
            }
            AdaptiveChangeKind.SUGGESTION_APPLIED -> {
                val kind = runCatching { AdaptiveSuggestionKind.valueOf(change.subject) }.getOrNull() ?: return
                undoSuggestion(kind)
                update {
                    it.copy(declinedUntil = it.declinedUntil + (kind.name to now() + AdaptivePolicy.DECLINE_FOR_MS)).markReverted(changeId)
                }
            }
            AdaptiveChangeKind.SOURCE_RECOVERED,
            AdaptiveChangeKind.SOURCE_LAPSED,
            AdaptiveChangeKind.TUNING_LAPSED -> Unit
        }
    }

    override suspend fun restoreSource(key: String, keepOn: Boolean) {
        update { AdaptivePolicy.restore(it, key, keepOn, now()) }
    }

    override suspend fun applySuggestion(kind: AdaptiveSuggestionKind) {
        val suggestion = _state.value.suggestions.firstOrNull { it.kind == kind } ?: return
        applyToSettings(suggestion)
        val nowMs = now()
        update { current ->
            current.copy(suggestions = current.suggestions.filterNot { it.kind == kind })
                .withChanges(listOf(AdaptivePolicy.appliedChange(suggestion, nowMs)), nowMs)
                .let { it.copy(seenUpToMs = maxOf(it.seenUpToMs, nowMs)) }
        }
    }

    override suspend fun declineSuggestion(kind: AdaptiveSuggestionKind) {
        update {
            it.copy(
                suggestions = it.suggestions.filterNot { suggestion -> suggestion.kind == kind },
                declinedUntil = it.declinedUntil + (kind.name to now() + AdaptivePolicy.DECLINE_FOR_MS),
            )
        }
    }

    override fun markSeen() {
        if (_state.value.unseenChanges == 0) return
        scope.launch(ioDispatcher) { update { it.copy(seenUpToMs = now()) } }
    }

    override suspend fun habitDueNow(): WeeklyHabit? {
        loaded.await()
        val current = _state.value
        if (!current.enabled) return null
        val now = LocalDateTime.now()
        val habit = AdaptivePolicy.habitFor(current.habits, now) ?: return null
        val today = now.toLocalDate().toEpochDay()
        if (current.habitSnoozedOn[habit.key] == today || AdaptivePolicy.declined(current, habit.key, now())) return null
        val slot = AdaptivePolicy.slotOf(today, now.hour)
        val openedNow = telemetry.get().habitsSince(slot.day, setOf("playlistOpen")).any {
            it.key == habit.playlistId.toString() && AdaptivePolicy.slotOf(it.epochDay, it.hour) == slot
        }
        return habit.takeUnless { openedNow }
    }

    override suspend fun snoozeHabit(habit: WeeklyHabit) {
        val today = LocalDate.now().toEpochDay()
        update { it.copy(habitSnoozedOn = it.habitSnoozedOn.filterValues { day -> day >= today - 1 } + (habit.key to today)) }
    }

    override suspend fun stopHabit(habit: WeeklyHabit) {
        update {
            it.copy(
                habits = it.habits.filterNot { other -> other.key == habit.key },
                declinedUntil = it.declinedUntil + (habit.key to now() + AdaptivePolicy.HABIT_STOP_MS),
            )
        }
    }

    /** Run by [com.tanos.inami.data.work.StreamCacheWarmWorker]; returns the delay until the next useful run. */
    internal suspend fun runCacheWarm(): Long? {
        loaded.await()
        val current = _state.value
        if (!current.enabled || !current.tuning.warmStreamCache || current.roughHours.isEmpty()) return null
        val nowMs = now()
        val zone = ZoneId.systemDefault()
        val plays = telemetry.get().streamFullPlaysSince(nowMs - WARM_PLAYS_WINDOW_MS)
        val picks = AdaptivePolicy.warmPicks(
            plays.map { it.songId to Instant.ofEpochMilli(it.playedAtMs).atZone(zone).hour },
            current.roughHours,
        )
        val bySong = plays.associateBy { it.songId }
        val tracks = picks.mapNotNull { id -> bySong[id]?.toRemoteTrack() }
        if (tracks.isNotEmpty()) {
            val (songs, bytes) = cacheWarmer.get().warm(tracks, AdaptivePolicy.WARM_BUDGET_BYTES)
            update { it.copy(lastCacheWarm = CacheWarmReport(now(), songs, bytes)) }
        }
        return AdaptivePolicy.nextWarmDelayMs(LocalDateTime.now(), current.roughHours)
    }

    private fun StreamFullPlay.toRemoteTrack(): RemoteTrack? {
        // The stream cache holds songs from the web; the user's own server is as near as it gets.
        val target = LibraryStreams.parse(mediaUri)?.takeUnless { LibraryStreams.isOwn(mediaUri) } ?: return null
        return RemoteTrack(
            sourceId = target.sourceUrl,
            sourceUrl = target.sourceUrl,
            title = title,
            artist = artist.takeIf(String::isNotBlank),
            album = album.takeIf(String::isNotBlank),
            durationMs = durationMs,
            backend = target.backend,
        )
    }

    /** One pending warm run, timed an hour before the next slow hour and only on unmetered networks. */
    private fun syncWarmWork(state: AdaptiveState) {
        val wanted = state.enabled && state.tuning.warmStreamCache && state.roughHours.isNotEmpty()
        if (warmWorkWanted == wanted) return
        warmWorkWanted = wanted
        runCatching {
            if (wanted) {
                StreamCacheWarmWorker.schedule(
                    workManager.get(),
                    AdaptivePolicy.nextWarmDelayMs(LocalDateTime.now(), state.roughHours),
                    ExistingWorkPolicy.KEEP,
                )
            } else {
                workManager.get().cancelUniqueWork(StreamCacheWarmWorker.UNIQUE)
            }
        }
    }

    private suspend fun applyToSettings(suggestion: AdaptiveSuggestion) {
        val settings = settingsRepository.get()
        when (suggestion.kind) {
            AdaptiveSuggestionKind.BEDTIME_SLEEP_TIMER -> {
                settings.setAutomaticSleepTimerSchedule(AutomaticSleepTimerSchedule.MIDNIGHT)
                settings.setAutomaticSleepTimerBedtimeMinutes(suggestion.value)
                settings.setAutomaticSleepTimerEnabled(true)
            }
            AdaptiveSuggestionKind.AUTO_TRANSLATE_LYRICS -> settings.setAutoTranslateLyrics(true)
            AdaptiveSuggestionKind.SKIP_AWARE_RANKING ->
                settings.updateListeningHabits { it.copy(skipAwareRanking = true) }
            AdaptiveSuggestionKind.SMART_SHUFFLE -> settings.setSmartShuffleEnabled(true)
            AdaptiveSuggestionKind.WIFI_ONLY_DOWNLOADS -> settings.setDownloadOnWifiOnly(true)
            AdaptiveSuggestionKind.AMBIENCE_SOUND -> settings.updateAmbience {
                it.copy(sound = AmbienceSound.entries.getOrElse(suggestion.value) { AmbienceSound.RAIN })
            }
        }
    }

    private suspend fun undoSuggestion(kind: AdaptiveSuggestionKind) {
        val settings = settingsRepository.get()
        when (kind) {
            AdaptiveSuggestionKind.BEDTIME_SLEEP_TIMER -> settings.setAutomaticSleepTimerEnabled(false)
            AdaptiveSuggestionKind.AUTO_TRANSLATE_LYRICS -> settings.setAutoTranslateLyrics(false)
            AdaptiveSuggestionKind.SKIP_AWARE_RANKING ->
                settings.updateListeningHabits { it.copy(skipAwareRanking = false) }
            AdaptiveSuggestionKind.SMART_SHUFFLE -> settings.setSmartShuffleEnabled(false)
            AdaptiveSuggestionKind.WIFI_ONLY_DOWNLOADS -> settings.setDownloadOnWifiOnly(false)
            AdaptiveSuggestionKind.AMBIENCE_SOUND -> settings.updateAmbience { it.copy(sound = AmbienceSound.RAIN) }
        }
    }

    private suspend fun evaluateIfStale(staleAfterMs: Long) {
        loaded.await()
        val current = _state.value
        if (!current.enabled || now() - current.evaluatedAtMs < staleAfterMs) return
        if (!evaluating.compareAndSet(false, true)) return
        try {
            evaluate()
        } finally {
            evaluating.set(false)
        }
    }

    /** Reads behaviour outside the lock, then applies it to the newest state so concurrent reports survive. */
    private suspend fun evaluate() {
        val nowMs = now()
        val settings = settingsRepository.get().observeSettings().first()
        val habits = if (settings.telemetryEnabled) runCatching { readHabits(nowMs, settings) }.getOrNull() else null
        val streaming = settings.streamingEnabled && !settings.networking.isOffline
        update { latest ->
            var next = AdaptivePolicy.lapsed(AdaptivePolicy.retryDue(latest, nowMs), nowMs).copy(evaluatedAtMs = nowMs)
            if (habits != null) {
                val slowStart = habits.slowStreamStartMs
                if (slowStart != null && !next.tuning.earlyStreamPreload &&
                    !AdaptivePolicy.declined(next, AdaptivePolicy.FAST_STREAM_STARTS, nowMs)
                ) {
                    next = next.copy(tuning = next.tuning.copy(earlyStreamPreload = true, earlyStreamPreloadSinceMs = nowMs))
                        .withChanges(listOf(AdaptivePolicy.fastStreamChange(slowStart, nowMs)), nowMs)
                }
                if (streaming && habits.roughHours.isNotEmpty() && !next.tuning.warmStreamCache &&
                    !AdaptivePolicy.declined(next, AdaptivePolicy.STREAM_CACHE_WARMING, nowMs)
                ) {
                    next = next.copy(tuning = next.tuning.copy(warmStreamCache = true, warmStreamCacheSinceMs = nowMs))
                        .withChanges(listOf(AdaptivePolicy.warmingChange(habits.roughHours, nowMs)), nowMs)
                }
                next = next.copy(
                    suggestions = habits.suggestions.filterNot { AdaptivePolicy.declined(next, it.kind.name, nowMs) },
                    shortcuts = habits.shortcuts,
                    habits = habits.weekly.filterNot { AdaptivePolicy.declined(next, it.key, nowMs) },
                    roughHours = habits.roughHours,
                )
            }
            next
        }
    }

    private class Habits(
        val slowStreamStartMs: Long?,
        val suggestions: List<AdaptiveSuggestion>,
        val shortcuts: List<String>,
        val weekly: List<WeeklyHabit>,
        val roughHours: List<Int>,
    )

    private suspend fun readHabits(nowMs: Long, settings: AppSettings): Habits {
        val source = telemetry.get()
        val zone = ZoneId.systemDefault()
        val firstDay = Instant.ofEpochMilli(nowMs - HABIT_WINDOW_MS).atZone(zone).toLocalDate().toEpochDay()
        val daysUsed = source.habitsSince(firstDay, setOf("app"))
            .filter { it.key == "foreground" }
            .mapTo(HashSet()) { AdaptivePolicy.slotOf(it.epochDay, it.hour).day }
            .size
        val recent = source.totalsSince(
            nowMs - HABIT_WINDOW_MS,
            setOf("wait", "lyricsScreen", "skip15", "fullPlay", "playerMode", "download", "ambienceSound"),
        )
        fun total(category: String, key: String): TelemetryTotal? = recent.firstOrNull { it.category == category && it.key == key }
        fun counted(category: String, keyPrefix: String = ""): Long = recent
            .filter { it.category == category && it.key.startsWith(keyPrefix) }
            .sumOf { it.count }

        val streamLoads = total("wait", "loadCount:STREAM")?.count ?: 0L
        val streamLoadMs = total("wait", "loadMs:STREAM")?.value ?: 0L
        val streamLoadDays = source.rowsSince(nowMs - HABIT_WINDOW_MS, "wait", "loadMs:STREAM")
            .mapTo(HashSet()) { Instant.ofEpochMilli(it.atMs).atZone(zone).toLocalDate().toEpochDay() }
            .size
        val translateTaps = (total("lyricsScreen", "translationShow")?.count ?: 0L) +
            (total("lyricsScreen", "translationFetch")?.count ?: 0L)

        val suggestions = if (daysUsed < AdaptivePolicy.SUGGESTION_MIN_DAYS) emptyList() else buildList {
            if (!settings.automaticSleepTimerEnabled) {
                val starts = source.timesSince(nowMs - HABIT_WINDOW_MS, "sleepTimer", "genre:").map { atMs ->
                    val local = Instant.ofEpochMilli(atMs).atZone(zone)
                    AdaptivePolicy.BedtimeStart(local.toLocalDate().toEpochDay(), local.hour * 60 + local.minute)
                }
                AdaptivePolicy.bedtimeMinutes(starts)?.let { add(AdaptivePolicy.bedtimeSuggestion(it)) }
            }
            if (!settings.autoTranslateLyrics && translateTaps >= AdaptivePolicy.TRANSLATE_TAPS) {
                add(AdaptivePolicy.translateSuggestion(translateTaps))
            }
            if (!settings.listeningHabits.skipAwareRanking) {
                AdaptivePolicy.skipAwareSuggestion(
                    skips = counted("skip15", "song:"),
                    fullPlays = counted("fullPlay", "song:"),
                )?.let(::add)
            }
            if (!settings.smartShuffleEnabled) {
                AdaptivePolicy.smartShuffleSuggestion(
                    shuffleOns = total("playerMode", "shuffleOn")?.count ?: 0L,
                    modeChanges = counted("playerMode", "shuffle"),
                )?.let(::add)
            }
            if (!settings.downloadOnWifiOnly) {
                AdaptivePolicy.wifiOnlySuggestion(
                    failures = counted("download", "failed:"),
                    starts = counted("download", "start:"),
                )?.let(::add)
            }
            AdaptivePolicy.ambienceSuggestion(
                current = settings.ambience.sound,
                starts = recent.filter { it.category == "ambienceSound" }.associate { it.key to it.count },
            )?.let(::add)
        }
        val opens = source.totalsSince(nowMs - SHORTCUT_WINDOW_MS, setOf("settingsSection")).associate { it.key to it.count }

        val today = LocalDate.now().toEpochDay()
        val habitRows = source.habitsSince(today - AdaptivePolicy.HABIT_WEEKS * 7 - 1, setOf("playlistOpen", "app"))
            .filter { it.category == "playlistOpen" || it.key == "foreground" }
        val dao = telemetryDao.get()
        val weekly = AdaptivePolicy.weeklyHabits(habitRows, today).mapNotNull { candidate ->
            val name = runCatching { dao.playlistName(candidate.playlistId) }.getOrNull() ?: return@mapNotNull null
            WeeklyHabit(candidate.playlistId, name, candidate.weekday, candidate.part, candidate.hits, candidate.chances, candidate.otherPercent)
        }

        fun samples(rows: List<TelemetryRow>) = rows.map { row ->
            val local = Instant.ofEpochMilli(row.atMs).atZone(zone)
            AdaptivePolicy.HourSample(local.toLocalDate().toEpochDay(), local.hour, row.count, row.value)
        }
        val roughHours = AdaptivePolicy.roughHours(
            loads = samples(source.rowsSince(nowMs - HABIT_WINDOW_MS, "wait", "loadMs:STREAM")),
            stalls = samples(source.rowsSince(nowMs - HABIT_WINDOW_MS, "wait", "bufferCount")),
        )
        return Habits(
            slowStreamStartMs = AdaptivePolicy.slowStreamStartMs(streamLoads, streamLoadMs, streamLoadDays),
            suggestions = suggestions,
            shortcuts = AdaptivePolicy.shortcuts(opens),
            weekly = weekly,
            roughHours = roughHours,
        )
    }

    private suspend fun update(transform: (AdaptiveState) -> AdaptiveState) {
        loaded.await()
        mutex.withLock {
            val current = _state.value
            val next = transform(current)
            if (next != current) {
                _state.value = next
                scheduleSave()
                syncWarmWork(next)
            }
        }
    }

    private fun AdaptiveState.markReverted(changeId: String) =
        copy(changes = changes.map { if (it.id == changeId) it.copy(reverted = true) else it })

    private fun scheduleSave() {
        if (!saveScheduled.compareAndSet(false, true)) return
        scope.launch(ioDispatcher) {
            delay(SAVE_DELAY_MS)
            saveScheduled.set(false)
            save(_state.value)
        }
    }

    private fun load(): AdaptiveState? = runCatching {
        if (!file.baseFile.exists()) return null
        json.decodeFromString<AdaptiveState>(file.readFully().decodeToString())
    }.getOrNull()

    private fun save(state: AdaptiveState) {
        val stream = runCatching { file.startWrite() }.getOrNull() ?: return
        runCatching {
            stream.write(json.encodeToString(AdaptiveState.serializer(), state).encodeToByteArray())
            file.finishWrite(stream)
        }.onFailure { file.failWrite(stream) }
    }

    private fun now() = System.currentTimeMillis()

    private companion object {
        const val FILE_NAME = "adaptive_state.json"
        const val SAVE_DELAY_MS = 5_000L
        const val STARTUP_EVALUATE_DELAY_MS = 30_000L
        const val STALE_AFTER_MS = 6 * 60 * 60 * 1000L
        const val REFRESH_STALE_AFTER_MS = 60 * 60 * 1000L
        const val HABIT_WINDOW_MS = 14 * 24 * 60 * 60 * 1000L
        const val SHORTCUT_WINDOW_MS = 30 * 24 * 60 * 60 * 1000L
        const val WARM_PLAYS_WINDOW_MS = 60 * 24 * 60 * 60 * 1000L
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }
}
