package com.tanos.inami.playback.audio.equalizer

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.EqualizerAssignmentContext
import com.tanos.inami.data.EqualizerAssignmentResolver
import com.tanos.inami.data.EqualizerRepository
import com.tanos.inami.data.EqualizerState
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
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
    playerController: PlayerController,
    assignmentResolver: EqualizerAssignmentResolver,
    outputRouteMonitor: EqualizerOutputRouteMonitor,
    runtime: EqualizerRuntime,
    analyzer: EqualizerAnalyzer,
    @ApplicationScope scope: CoroutineScope,
) {
    init {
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
                    val presetId = assignmentResolver.resolvePresetId(
                        assignments = current.assignments,
                        context = context,
                        globalPresetId = current.state.activePreset.id,
                        automationEnabled = equalizerSettings.assignmentAutomationEnabled,
                    )
                    val preset = current.presets.firstOrNull { it.id == presetId } ?: current.state.activePreset
                    runtime.submit(preset, current.state.enabled)
                }
        }
    }
}
