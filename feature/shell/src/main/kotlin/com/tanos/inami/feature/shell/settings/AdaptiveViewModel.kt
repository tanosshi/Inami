package com.tanos.inami.feature.shell.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.AdaptiveRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AdaptiveChange
import com.tanos.inami.model.CacheWarmReport
import com.tanos.inami.model.WeeklyHabit
import com.tanos.inami.model.AdaptiveSuggestion
import com.tanos.inami.model.AdaptiveSuggestionKind
import com.tanos.inami.model.AmbienceSound
import com.tanos.inami.model.SourceHealth
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.StreamFallbackSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class AdaptiveSourceUi(val key: String, val name: String, val health: SourceHealth)

@Immutable
data class AdaptiveSourceAreaUi(val area: String, val title: String, val sources: List<AdaptiveSourceUi>)

@Immutable
data class AdaptiveUi(
    val enabled: Boolean,
    val telemetryEnabled: Boolean,
    val suggestions: List<AdaptiveSuggestion>,
    val changes: List<AdaptiveChange>,
    val unseenChanges: Int,
    val seenUpToMs: Long,
    val sourceAreas: List<AdaptiveSourceAreaUi>,
    val shortcuts: List<SettingsCategory>,
    val habits: List<WeeklyHabit>,
    val roughHours: List<Int>,
    val cacheWarming: Boolean,
    val lastCacheWarm: CacheWarmReport?,
    val busy: Set<String>,
)

@HiltViewModel
class AdaptiveViewModel @Inject constructor(
    private val adaptive: AdaptiveRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    private data class SettingsFacts(
        val telemetry: Boolean,
        val bedtimeTimer: Boolean,
        val autoTranslate: Boolean,
        val skipAware: Boolean,
        val smartShuffle: Boolean,
        val wifiOnlyDownloads: Boolean,
        val ambienceSound: AmbienceSound,
    )

    private val busy = MutableStateFlow<Set<String>>(emptySet())

    val ui: StateFlow<AdaptiveUi?> = combine(
        adaptive.state,
        settingsRepository.observeSettings()
            .map {
                SettingsFacts(
                    telemetry = it.telemetryEnabled,
                    bedtimeTimer = it.automaticSleepTimerEnabled,
                    autoTranslate = it.autoTranslateLyrics,
                    skipAware = it.listeningHabits.skipAwareRanking,
                    smartShuffle = it.smartShuffleEnabled,
                    wifiOnlyDownloads = it.downloadOnWifiOnly,
                    ambienceSound = it.ambience.sound,
                )
            }
            .distinctUntilChanged(),
        busy,
    ) { state, facts, running ->
        AdaptiveUi(
            enabled = state.enabled,
            telemetryEnabled = facts.telemetry,
            // A suggestion the user already followed by hand is no longer worth showing.
            suggestions = if (!state.enabled) emptyList() else state.suggestions.filterNot {
                when (it.kind) {
                    AdaptiveSuggestionKind.BEDTIME_SLEEP_TIMER -> facts.bedtimeTimer
                    AdaptiveSuggestionKind.AUTO_TRANSLATE_LYRICS -> facts.autoTranslate
                    AdaptiveSuggestionKind.SKIP_AWARE_RANKING -> facts.skipAware
                    AdaptiveSuggestionKind.SMART_SHUFFLE -> facts.smartShuffle
                    AdaptiveSuggestionKind.WIFI_ONLY_DOWNLOADS -> facts.wifiOnlyDownloads
                    AdaptiveSuggestionKind.AMBIENCE_SOUND -> facts.ambienceSound.ordinal == it.value
                }
            },
            changes = state.changes,
            unseenChanges = state.unseenChanges,
            seenUpToMs = state.seenUpToMs,
            sourceAreas = SOURCE_AREAS.mapNotNull { (area, title) ->
                state.sourcesIn(area)
                    .map { (name, health) -> AdaptiveSourceUi("$area:$name", name, health) }
                    .sortedWith(
                        compareBy<AdaptiveSourceUi> { it.health.status.order() }
                            .thenByDescending { it.health.usefulCount }
                            .thenBy { it.name },
                    )
                    .takeIf { it.isNotEmpty() }
                    ?.let { AdaptiveSourceAreaUi(area, title, it) }
            },
            shortcuts = state.shortcuts.mapNotNull(SettingsCategory::fromTitle)
                .filter { it != SettingsCategory.DIAGNOSTICS }
                .distinct()
                .take(SHORTCUTS),
            habits = state.habits,
            roughHours = state.roughHours,
            cacheWarming = state.enabled && state.tuning.warmStreamCache,
            lastCacheWarm = state.lastCacheWarm,
            busy = running,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        adaptive.refreshSoon()
    }

    fun setEnabled(enabled: Boolean) = once("enabled") { adaptive.setEnabled(enabled) }

    fun revert(change: AdaptiveChange) = once(change.id) { adaptive.revert(change.id) }

    fun restoreSource(source: AdaptiveSourceUi, keepOn: Boolean) = once(source.key) { adaptive.restoreSource(source.key, keepOn) }

    fun apply(kind: AdaptiveSuggestionKind) = once(kind.name) { adaptive.applySuggestion(kind) }

    fun decline(kind: AdaptiveSuggestionKind) = once(kind.name) { adaptive.declineSuggestion(kind) }

    fun markSeen() = adaptive.markSeen()

    fun stopHabit(habit: WeeklyHabit) = once(habit.key) { adaptive.stopHabit(habit) }

    /** One run per action at a time, so double taps never apply or undo twice. */
    private fun once(key: String, action: suspend () -> Unit) {
        if (key in busy.value) return
        busy.update { it + key }
        viewModelScope.launch {
            try {
                action()
            } finally {
                busy.update { it - key }
            }
        }
    }

    private fun SourceHealthStatus.order() = when (this) {
        SourceHealthStatus.OFF -> 0
        SourceHealthStatus.SLOWED -> 1
        SourceHealthStatus.HEALTHY -> 2
    }

    private companion object {
        val SOURCE_AREAS = listOf(
            "lyrics" to "Lyrics sources",
            "covers" to "Cover sources",
            "comments" to "Comment sources",
            "search" to "Search sources",
            StreamFallbackSource.AREA to "Stream fallbacks",
        )
        const val SHORTCUTS = 3
    }
}
