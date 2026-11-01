package com.tanos.inami.playback.audio.equalizer

import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.EqualizerAssignmentContext
import com.tanos.inami.data.EqualizerAssignmentResolver
import com.tanos.inami.data.EqualizerRepository
import com.tanos.inami.data.EqualizerState
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.equalizerAlbumAssignmentKey
import com.tanos.inami.data.equalizerArtistAssignmentKey
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.EqualizerAssignment
import com.tanos.inami.model.EqualizerPreset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private data class EqualizerBridgeConfig(
    val state: EqualizerState,
    val presets: List<EqualizerPreset>,
    val assignments: List<EqualizerAssignment>,
    val settings: AppSettings,
)

@Singleton
class EqualizerPlaybackBridge @Inject constructor(
    repository: EqualizerRepository,
    settingsRepository: SettingsRepository,
    @LocalBackend playerController: PlayerController,
    assignmentResolver: EqualizerAssignmentResolver,
    outputRouteMonitor: EqualizerOutputRouteMonitor,
    runtime: EqualizerRuntime,
    analyzer: EqualizerAnalyzer,
    @ApplicationScope scope: CoroutineScope,
    telemetry: TelemetryRepository,
) {
    init {
        var lastApplied: Pair<String, Boolean>? = null
        val config = combine(
            repository.state,
            repository.presets,
            repository.assignments,
            settingsRepository.observeSettings(),
        ) { state, presets, assignments, settings ->
            EqualizerBridgeConfig(state, presets, assignments, settings)
        }
        val assignmentContext = combine(playerController.state, outputRouteMonitor.route) { playback, route ->
            EqualizerAssignmentContext(
                outputKeys = route.assignmentKeys,
                albumKey = playback.currentSong?.album?.takeIf(String::isNotBlank)?.let(::equalizerAlbumAssignmentKey),
                artistKey = playback.currentSong?.artist?.takeIf(String::isNotBlank)?.let(::equalizerArtistAssignmentKey),
            )
        }
        scope.launch {
            combine(config, assignmentContext) { current, context -> current to context }
                .distinctUntilChanged()
                .collect { (current, context) ->
                    val equalizerSettings = current.settings.equalizer
                    analyzer.configure(equalizerSettings.analyzerEnabled, equalizerSettings.analyzerPosition)
                    val preset = assignmentResolver.resolvePreset(
                        assignments = current.assignments,
                        presets = current.presets,
                        context = context,
                        globalPreset = current.state.activePreset,
                        automationEnabled = equalizerSettings.assignmentAutomationEnabled,
                    )
                    runtime.submit(preset, current.state.enabled)
                    val applied = preset.id to current.state.enabled
                    if (applied != lastApplied) {
                        // The first value is just the restored state, not a switch.
                        if (lastApplied != null && current.state.enabled) {
                            val automatic = preset.id != current.state.activePreset.id
                            telemetry.record("eqPreset", "${preset.name}:${if (automatic) "auto" else "manual"}")
                        }
                        if (lastApplied != null && lastApplied?.second != current.state.enabled) {
                            telemetry.record("eqPower", if (current.state.enabled) "on" else "off")
                        }
                        lastApplied = applied
                    }
                }
        }
    }
}
