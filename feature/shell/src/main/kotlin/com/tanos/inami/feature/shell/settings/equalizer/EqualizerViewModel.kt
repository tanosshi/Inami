package com.tanos.inami.feature.shell.settings.equalizer

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.EqualizerRepository
import com.tanos.inami.data.EqualizerState
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.equalizer.io.EqualizerImportExportManager
import com.tanos.inami.model.BuiltInEqualizerPresets
import com.tanos.inami.model.EqualizerAppSettings
import com.tanos.inami.model.EqualizerAssignment
import com.tanos.inami.model.EqualizerAssignmentTargetType
import com.tanos.inami.model.BandQBehavior
import com.tanos.inami.model.EqualizerAutomaticQ
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerBandLayoutRequest
import com.tanos.inami.model.EqualizerCurveFitter
import com.tanos.inami.model.EqualizerCurvePoint
import com.tanos.inami.model.EqualizerExportDocument
import com.tanos.inami.model.EqualizerExportFormat
import com.tanos.inami.model.EqualizerImportPreview
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerPresetSource
import com.tanos.inami.model.EqualizerUiMode
import com.tanos.inami.model.ListeningLabSize
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.SpectrumPosition
import com.tanos.inami.model.hasSameConfigurationAs
import com.tanos.inami.model.isSimpleCompatible
import com.tanos.inami.model.supportsGainControl
import com.tanos.inami.model.validated
import com.tanos.inami.playback.audio.equalizer.EqualizerAnalyzer
import com.tanos.inami.playback.audio.equalizer.EqualizerAnalyzerMeters
import com.tanos.inami.playback.audio.equalizer.EqualizerOutputRoute
import com.tanos.inami.playback.audio.equalizer.EqualizerOutputRouteMonitor
import com.tanos.inami.playback.audio.equalizer.EqualizerRuntime
import com.tanos.inami.playback.audio.equalizer.EqualizerSpectrumSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.SavedStateHandle
import com.tanos.inami.common.removeIfEmpty

// Sections (top-level declarations, file order — search the name):
//   ListeningComparison
//   EqualizerBaseState
//   EqualizerContentBase
//   ListeningSignals
//   ListeningControlState
//   EqualizerIoState
//   EqualizerUiState
//   PlaybackSnapshot
//   EqualizerViewModel

enum class ListeningComparison { ORIGINAL, A, B }

private const val MAX_EDITOR_UNDO = 30
private const val RUNTIME_UPDATE_INTERVAL_MS = 20L

private data class EqualizerBaseState(
    val equalizer: EqualizerState,
    val presets: List<EqualizerPreset>,
    val assignments: List<EqualizerAssignment>,
    val settings: EqualizerAppSettings,
)

private data class EqualizerContentBase(
    val base: EqualizerBaseState,
    val editor: EqualizerEditorState,
)

private data class ListeningSignals(
    val playback: PlaybackState,
    val outputRoute: EqualizerOutputRoute,
)

private data class ListeningControlState(
    val active: Boolean = false,
    val comparison: ListeningComparison = ListeningComparison.A,
    val temporarySongActive: Boolean = false,
    val loopEnabled: Boolean = false,
    val loopStartMs: Long = 0L,
    val loopEndMs: Long = 0L,
)

private data class EqualizerIoState(
    val importPreview: EqualizerImportPreview? = null,
    val pendingExport: EqualizerExportDocument? = null,
    val message: String? = null,
)

data class EqualizerUiState(
    val loading: Boolean = true,
    val settings: EqualizerAppSettings = EqualizerAppSettings(),
    val activePreset: EqualizerPreset = BuiltInEqualizerPresets.flat,
    val savedBaseline: EqualizerPreset = BuiltInEqualizerPresets.flat,
    val selectedBandId: String? = null,
    val soloBandId: String? = null,
    val gainRangeDb: Float = 12f,
    val graphTool: EqualizerGraphTool = EqualizerGraphTool.SELECT,
    val drawSmoothing: EqualizerDrawSmoothing = EqualizerDrawSmoothing.MEDIUM,
    val canUndo: Boolean = false,
    val curveFitRmsErrorDb: Double? = null,
    val curveFitMaximumErrorDb: Double? = null,
    val editorMessage: String? = null,
    val sourcePresetId: String? = BuiltInEqualizerPresets.flat.id,
    val sourcePresetKind: PresetKind = PresetKind.BUILT_IN,
    val isDirty: Boolean = false,
    val saveDialogVisible: Boolean = false,
    val pendingSaveMode: PresetSaveMode? = null,
    val pendingNavigation: PendingEditorNavigation? = null,
    val leaveReady: Boolean = false,
    val presets: List<EqualizerPreset> = BuiltInEqualizerPresets.all,
    val assignments: List<EqualizerAssignment> = emptyList(),
    val playback: PlaybackState = PlaybackState(),
    val librarySongs: List<Song> = emptyList(),
    val spectrum: EqualizerSpectrumSnapshot = EqualizerSpectrumSnapshot(),
    val meters: EqualizerAnalyzerMeters = EqualizerAnalyzerMeters(),
    val outputRoute: EqualizerOutputRoute = EqualizerOutputRoute(),
    val listeningComparison: ListeningComparison = ListeningComparison.A,
    val temporarySongActive: Boolean = false,
    val loopEnabled: Boolean = false,
    val loopStartMs: Long = 0L,
    val loopEndMs: Long = 0L,
    val importPreview: EqualizerImportPreview? = null,
    val pendingExport: EqualizerExportDocument? = null,
    val message: String? = null,
    val errorMessage: String? = null,
)

private data class PlaybackSnapshot(
    val queue: List<MediaItemSpec>,
    val index: Int,
    val positionMs: Long,
    val playing: Boolean,
    val repeatMode: RepeatMode,
    val shuffleEnabled: Boolean,
)

@HiltViewModel
class EqualizerViewModel @Inject constructor(
    private val repository: EqualizerRepository,
    private val settingsRepository: SettingsRepository,
    private val importExportManager: EqualizerImportExportManager,
    private val playerController: PlayerController,
    musicRepository: MusicRepository,
    private val runtime: EqualizerRuntime,
    private val analyzer: EqualizerAnalyzer,
    outputRouteMonitor: EqualizerOutputRouteMonitor,
    @ApplicationContext private val context: Context,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val actionError = MutableStateFlow<String?>(null)
    private val editorState = MutableStateFlow(EqualizerEditorState())
    private val listeningControl = MutableStateFlow(ListeningControlState())
    private val ioState = MutableStateFlow(EqualizerIoState())
    private var playbackSnapshot: PlaybackSnapshot? = null
    private var lastLoopSeekAt = 0L
    private var runtimeUpdateJob: Job? = null
    private var drawFitJob: Job? = null
    private var lastRuntimeUpdateAt = 0L
    private val useLowPowerAnalyzer =
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true ||
            Runtime.getRuntime().availableProcessors() <= 4

    private val baseState = combine(
        repository.state,
        repository.presets,
        repository.assignments,
        settingsRepository.observeSettings(),
    ) { state, presets, assignments, settings ->
        EqualizerBaseState(state, presets, assignments, settings.equalizer)
    }
    private val contentBase = combine(baseState, editorState) { base, editor ->
        EqualizerContentBase(base, editor)
    }
    private val listeningSignals = combine(
        playerController.state,
        playerController.positionState,
        outputRouteMonitor.route,
    ) { playback, position, route -> ListeningSignals(playback.copy(positionMs = position.positionMs), route) }
    private val contentState = combine(
        contentBase,
        listeningSignals,
        musicRepository.observeSongs(),
        listeningControl,
        ioState,
    ) { content, signals, songs, listening, io ->
        val base = content.base
        val editor = content.editor
        EqualizerUiState(
            loading = false,
            settings = base.settings,
            activePreset = editor.workingPreset,
            savedBaseline = editor.savedBaseline,
            selectedBandId = editor.selectedBandId,
            soloBandId = editor.soloBandId,
            gainRangeDb = editor.gainRangeDb,
            graphTool = editor.graphTool,
            drawSmoothing = editor.drawSmoothing,
            canUndo = editor.undoStack.isNotEmpty(),
            curveFitRmsErrorDb = editor.curveFitRmsErrorDb,
            curveFitMaximumErrorDb = editor.curveFitMaximumErrorDb,
            editorMessage = editor.editorMessage,
            sourcePresetId = editor.sourcePresetId,
            sourcePresetKind = editor.sourcePresetKind,
            isDirty = editor.isDirty,
            saveDialogVisible = editor.saveDialogVisible,
            pendingSaveMode = editor.saveMode,
            pendingNavigation = editor.pendingNavigation,
            leaveReady = editor.leaveReady,
            presets = base.presets,
            assignments = base.assignments,
            playback = signals.playback,
            librarySongs = songs,
            outputRoute = signals.outputRoute,
            listeningComparison = listening.comparison,
            temporarySongActive = listening.temporarySongActive,
            loopEnabled = listening.loopEnabled,
            loopStartMs = listening.loopStartMs,
            loopEndMs = listening.loopEndMs,
            importPreview = io.importPreview,
            pendingExport = io.pendingExport,
            message = io.message,
            errorMessage = if (base.equalizer.activePresetMissing) {
                "The selected preset couldn't be loaded. Flat was restored."
            } else {
                null
            },
        )
    }
    val spectrum = analyzer.spectrum
    val meters = analyzer.meters

    val uiState = combine(contentState, actionError) { state, error ->
        state.copy(errorMessage = error ?: state.errorMessage)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = EqualizerUiState(),
    )

    init {
        viewModelScope.launch {
            repository.state.collect { equalizer ->
                val editor = editorState.value
                if (!editor.initialized || (editor.sourcePresetId != equalizer.activePreset.id && !editor.isDirty)) {
                    editorState.value = EqualizerEditorState.fromPreset(equalizer.activePreset)
                }
            }
        }
        viewModelScope.launch {
            combine(playerController.positionState, listeningControl) { position, listening -> position to listening }
                .collect { (position, listening) ->
                    val now = System.currentTimeMillis()
                    if (
                        listening.loopEnabled && listening.loopEndMs - listening.loopStartMs >= 1_000L &&
                        position.positionMs >= listening.loopEndMs && now - lastLoopSeekAt >= 500L
                    ) {
                        lastLoopSeekAt = now
                        playerController.seekTo(listening.loopStartMs)
                    }
                }
        }
    }

    fun setEnabled(enabled: Boolean) {
        runtime.submit(editorState.value.workingPreset, enabled)
        launchAction { repository.setEnabled(enabled) }
    }

    /**
     * Applies a downloaded AutoEq parametric profile as the current draft, keeping the undo stack and
     * leaving saving to the user; the preset id is fresh so "Save" creates it instead of overwriting.
     */
    fun applyAutoEqProfile(label: String, profileText: String) = launchAction {
        val preview = importExportManager.previewImport(
            fileName = "${label.take(240)} ParametricEQ.txt",
            bytes = profileText.encodeToByteArray(),
        )
        val imported = preview.presets.firstOrNull() ?: error("This AutoEq profile had no filters")
        val applied = imported.copy(
            id = "autoeq:${UUID.randomUUID()}",
            name = label.take(100).ifBlank { imported.name },
            description = "AutoEq parametric profile · ${preview.formatName}",
        )
        val editor = editorState.value
        editorState.value = editor.copy(
            sourcePresetId = applied.id,
            sourcePresetKind = PresetKind.USER,
            workingPreset = applied,
            selectedBandId = applied.bands.firstOrNull()?.id,
            soloBandId = null,
            undoStack = (editor.undoStack + editor.workingPreset).takeLast(MAX_EDITOR_UNDO),
            curveFitRmsErrorDb = null,
            curveFitMaximumErrorDb = null,
            editorMessage = "AutoEq profile applied",
        )
        if (!repository.state.first().enabled) {
            runtime.submit(applied, true)
            repository.setEnabled(true)
        }
        applyListeningComparison()
    }

    fun requestPresetSelection(id: String) {
        val editor = editorState.value
        if (id == editor.sourcePresetId) return
        if (editor.isDirty) {
            editorState.value = editor.copy(pendingNavigation = PendingEditorNavigation.SelectPreset(id))
        } else {
            launchAction { activatePresetNow(id) }
        }
    }

    fun requestNavigateUp(): Boolean {
        val editor = editorState.value
        if (!editor.isDirty) return true
        editorState.value = editor.copy(pendingNavigation = PendingEditorNavigation.Leave)
        return false
    }

    fun cancelPendingNavigation() {
        editorState.value = editorState.value.copy(pendingNavigation = null)
    }

    fun discardPendingNavigation() {
        val editor = editorState.value
        val pending = editor.pendingNavigation ?: return
        val restored = EqualizerEditorState.fromPreset(editor.savedBaseline)
        editorState.value = when (pending) {
            PendingEditorNavigation.Leave -> restored.copy(leaveReady = true)
            is PendingEditorNavigation.SelectPreset -> restored
        }
        applyListeningComparison()
        if (pending is PendingEditorNavigation.SelectPreset) {
            launchAction { activatePresetNow(pending.presetId) }
        }
    }

    fun consumeLeaveReady() {
        editorState.value = editorState.value.copy(leaveReady = false)
    }

    fun requestSave(mode: PresetSaveMode? = null) {
        val editor = editorState.value
        if (!editor.isDirty) return
        val resolvedMode = mode ?: if (editor.sourcePresetKind == PresetKind.BUILT_IN) {
            PresetSaveMode.SAVE_AS_NEW
        } else {
            PresetSaveMode.UPDATE_EXISTING
        }
        editorState.value = editor.copy(saveDialogVisible = true, saveMode = resolvedMode)
    }

    fun dismissSaveDialog() {
        editorState.value = editorState.value.copy(saveDialogVisible = false, saveMode = null)
    }

    fun saveWorkingPreset(name: String, description: String?, mode: PresetSaveMode) = launchAction {
        val editor = editorState.value
        val safeName = name.trim().take(100)
        require(safeName.isNotEmpty()) { "Preset name is required" }
        val sourceId = editor.sourcePresetId
        val conflict = repository.presets.first().any { preset ->
            preset.name.equals(safeName, ignoreCase = true) &&
                (mode != PresetSaveMode.UPDATE_EXISTING || preset.id != sourceId)
        }
        require(!conflict) { "A preset named '$safeName' already exists" }
        val saved = when (mode) {
            PresetSaveMode.UPDATE_EXISTING -> {
                require(editor.sourcePresetKind == PresetKind.USER && sourceId != null) {
                    "Built-in presets must be saved as new"
                }
                editor.workingPreset.copy(
                    id = sourceId,
                    name = safeName,
                    description = description?.trim()?.take(500)?.takeIf { it.isNotBlank() },
                ).also { repository.savePreset(it, EqualizerPresetSource.USER) }
            }
            PresetSaveMode.SAVE_AS_NEW -> {
                editor.workingPreset.copy(
                    id = "user:${UUID.randomUUID()}",
                    name = safeName,
                    description = description?.trim()?.take(500)?.takeIf { it.isNotBlank() },
                ).also {
                    repository.savePreset(
                        it,
                        if (editor.sourcePresetKind == PresetKind.BUILT_IN) {
                            EqualizerPresetSource.FORKED_BUILTIN
                        } else {
                            EqualizerPresetSource.USER
                        },
                    )
                }
            }
        }
        repository.activatePreset(saved.id)
        val pending = editor.pendingNavigation
        editorState.value = EqualizerEditorState.fromPreset(saved)
        when (pending) {
            PendingEditorNavigation.Leave -> {
                editorState.value = editorState.value.copy(leaveReady = true)
            }
            is PendingEditorNavigation.SelectPreset -> activatePresetNow(pending.presetId)
            null -> applyListeningComparison()
        }
    }

    fun revertChanges() {
        val editor = editorState.value
        if (!editor.isDirty) return
        editorState.value = EqualizerEditorState.fromPreset(editor.savedBaseline)
        applyListeningComparison()
    }

    fun setUiMode(mode: EqualizerUiMode) {
        if (mode == EqualizerUiMode.SIMPLE) {
            val editor = editorState.value
            val selected = editor.workingPreset.bands.firstOrNull { it.id == editor.selectedBandId }
            if (selected != null && !selected.isSimpleCompatible()) {
                editorState.value = editor.copy(
                    selectedBandId = editor.workingPreset.bands.firstOrNull(EqualizerBand::isSimpleCompatible)?.id,
                    soloBandId = null,
                    editorMessage = "Advanced filters remain active and locked in Simple mode.",
                )
                applyListeningComparison()
            }
        }
        updateSettings { copy(uiMode = mode) }
    }

    fun setListeningLabSize(size: ListeningLabSize) = updateSettings { copy(listeningLabSize = size) }

    fun setScreenVisible(visible: Boolean) {
        analyzer.setLowPowerMode(useLowPowerAnalyzer)
        analyzer.setVisible(visible)
    }

    fun setAnalyzerEnabled(enabled: Boolean) {
        analyzer.configure(enabled, uiState.value.settings.analyzerPosition)
        updateSettings { copy(analyzerEnabled = enabled) }
    }

    fun setSpectrumPosition(position: SpectrumPosition) {
        analyzer.configure(uiState.value.settings.analyzerEnabled, position)
        updateSettings { copy(analyzerPosition = position) }
    }

    fun setLevelMatchEnabled(enabled: Boolean) {
        analyzer.setAudition(listeningControl.value.active, enabled)
        updateSettings { copy(levelMatchEnabled = enabled) }
    }

    fun setAssignmentAutomationEnabled(enabled: Boolean) =
        updateSettings { copy(assignmentAutomationEnabled = enabled) }

    fun selectBand(bandId: String?) {
        val editor = editorState.value
        val selected = bandId?.takeIf { id -> editor.workingPreset.bands.any { it.id == id } }
        editorState.value = editor.copy(selectedBandId = selected)
    }

    fun setSoloBand(bandId: String?) {
        val editor = editorState.value
        editorState.value = editor.copy(soloBandId = bandId?.takeUnless { it == editor.soloBandId })
        applyListeningComparison()
    }

    fun setGainRange(rangeDb: Float) {
        editorState.value = editorState.value.copy(gainRangeDb = rangeDb.coerceIn(6f, 24f))
    }

    fun setGraphTool(tool: EqualizerGraphTool) {
        val editor = editorState.value
        editorState.value = editor.copy(
            graphTool = tool,
            drawStartPreset = if (tool == EqualizerGraphTool.DRAW) {
                editor.drawStartPreset ?: editor.workingPreset
            } else {
                null
            },
            drawStartUndoSize = if (tool == EqualizerGraphTool.DRAW && editor.drawStartPreset == null) {
                editor.undoStack.size
            } else {
                0
            },
        )
    }

    fun setDrawSmoothing(smoothing: EqualizerDrawSmoothing) {
        editorState.value = editorState.value.copy(drawSmoothing = smoothing)
    }

    fun beginContinuousEdit() {
        val editor = editorState.value
        if (editor.continuousEditStart == null) {
            editorState.value = editor.copy(continuousEditStart = editor.workingPreset)
        }
    }

    fun endContinuousEdit() {
        val editor = editorState.value
        val start = editor.continuousEditStart ?: return
        val changed = !editor.workingPreset.hasSameConfigurationAs(start)
        editorState.value = editor.copy(
            continuousEditStart = null,
            undoStack = if (changed) (editor.undoStack + start).takeLast(MAX_EDITOR_UNDO) else editor.undoStack,
        )
        applyListeningComparison()
    }

    fun undoEdit() {
        val editor = editorState.value
        val previous = editor.undoStack.lastOrNull() ?: return
        editorState.value = editor.copy(
            workingPreset = previous,
            selectedBandId = editor.selectedBandId?.takeIf { id -> previous.bands.any { it.id == id } }
                ?: previous.bands.firstOrNull()?.id,
            soloBandId = null,
            undoStack = editor.undoStack.dropLast(1),
            continuousEditStart = null,
            editorMessage = "Edit undone",
        )
        applyListeningComparison()
    }

    fun cancelDraw() {
        drawFitJob?.cancel()
        drawFitJob = null
        val editor = editorState.value
        val start = editor.drawStartPreset
        editorState.value = editor.copy(
            workingPreset = start ?: editor.workingPreset,
            graphTool = EqualizerGraphTool.SELECT,
            drawStartPreset = null,
            drawStartUndoSize = 0,
            undoStack = editor.undoStack.take(editor.drawStartUndoSize),
            continuousEditStart = null,
            editorMessage = if (start != null) "Drawing cancelled" else editor.editorMessage,
        )
        applyListeningComparison()
    }

    fun finishDraw() {
        editorState.value = editorState.value.copy(
            graphTool = EqualizerGraphTool.SELECT,
            drawStartPreset = null,
            drawStartUndoSize = 0,
        )
    }

    fun updateBand(bandId: String, transform: (EqualizerBand) -> EqualizerBand) {
        val editor = editorState.value
        if (editor.workingPreset.bands.none { it.id == bandId }) return
        val transformedBand = transform(editor.workingPreset.bands.first { it.id == bandId }).copy(id = bandId)
        val safeBand = if (transformedBand.isSimpleCompatible()) {
            transformedBand.copy(
                frequencyHz = separateSimpleFrequency(
                    transformedBand.frequencyHz,
                    editor.workingPreset.bands.filterNot { it.id == bandId },
                ),
            )
        } else {
            transformedBand
        }
        val transformed = editor.workingPreset.bands.map { band ->
            if (band.id == bandId) safeBand else band
        }.sortedBy(EqualizerBand::frequencyHz)
        val oldFrequencies = editor.workingPreset.bands.sortedBy(EqualizerBand::frequencyHz).map(EqualizerBand::frequencyHz)
        val edited = editor.workingPreset.copy(
            bandLayout = editor.workingPreset.bandLayout?.copy(
                mode = if (transformed.map(EqualizerBand::frequencyHz) != oldFrequencies) {
                    com.tanos.inami.model.EqualizerBandLayoutMode.CUSTOM
                } else {
                    editor.workingPreset.bandLayout?.mode
                        ?: com.tanos.inami.model.EqualizerBandLayoutMode.CUSTOM
                },
            ),
            bands = EqualizerAutomaticQ.apply(transformed),
        ).validated()
        commitWorkingPreset(edited, selectedBandId = bandId)
    }

    fun addBand(frequencyHz: Double, gainDb: Double = 0.0, automaticWidth: Boolean = true) {
        val editor = editorState.value
        val simpleCount = editor.workingPreset.bands.count(EqualizerBand::isSimpleCompatible)
        if (uiState.value.settings.uiMode == EqualizerUiMode.SIMPLE && simpleCount >= 31) {
            editorState.value = editor.copy(editorMessage = "Simple mode supports up to 31 bands.")
            return
        }
        if (editor.workingPreset.bands.size >= com.tanos.inami.model.MAX_EQUALIZER_BANDS) {
            editorState.value = editor.copy(editorMessage = "This layout would exceed the DSP section limit.")
            return
        }
        val id = "editor:${UUID.randomUUID()}"
        val band = EqualizerBand(
            id = id,
            type = com.tanos.inami.model.EqualizerFilterType.PEAK,
            frequencyHz = separateSimpleFrequency(frequencyHz, editor.workingPreset.bands),
            gainDb = gainDb.coerceIn(-24.0, 24.0),
            qBehavior = if (automaticWidth) BandQBehavior.AUTOMATIC_FROM_SPACING else BandQBehavior.MANUAL,
            generatedByLayout = true,
            generatedBySimpleMode = true,
        )
        val edited = editor.workingPreset.copy(
            bandLayout = (editor.workingPreset.bandLayout ?: com.tanos.inami.model.EqualizerBandLayouts.infer(editor.workingPreset.bands))
                .copy(
                    mode = com.tanos.inami.model.EqualizerBandLayoutMode.CUSTOM,
                    preferredBandCount = simpleCount + 1,
                    spacing = com.tanos.inami.model.EqualizerBandSpacing.CUSTOM,
                ),
            bands = EqualizerAutomaticQ.apply((editor.workingPreset.bands + band).sortedBy(EqualizerBand::frequencyHz)),
        )
        commitWorkingPreset(edited, selectedBandId = id, message = "Band added")
    }

    fun removeBand(bandId: String) {
        val editor = editorState.value
        val band = editor.workingPreset.bands.firstOrNull { it.id == bandId } ?: return
        val compatibleCount = editor.workingPreset.bands.count(EqualizerBand::isSimpleCompatible)
        if (uiState.value.settings.uiMode == EqualizerUiMode.SIMPLE && band.isSimpleCompatible() && compatibleCount <= 3) {
            editorState.value = editor.copy(editorMessage = "Simple mode requires at least 3 bands.")
            return
        }
        val remaining = editor.workingPreset.bands.filterNot { it.id == bandId }
        val edited = editor.workingPreset.copy(
            bandLayout = editor.workingPreset.bandLayout?.copy(
                mode = com.tanos.inami.model.EqualizerBandLayoutMode.CUSTOM,
                preferredBandCount = remaining.count(EqualizerBand::isSimpleCompatible).coerceAtLeast(1),
                spacing = com.tanos.inami.model.EqualizerBandSpacing.CUSTOM,
            ),
            bands = EqualizerAutomaticQ.apply(remaining),
        )
        commitWorkingPreset(
            edited,
            selectedBandId = remaining.minByOrNull { kotlin.math.abs(kotlin.math.ln(it.frequencyHz / band.frequencyHz)) }?.id,
            message = "Band removed",
        )
    }

    fun duplicateBand(bandId: String) {
        val editor = editorState.value
        val source = editor.workingPreset.bands.firstOrNull { it.id == bandId } ?: return
        val copy = source.copy(
            id = "editor:${UUID.randomUUID()}",
            frequencyHz = (source.frequencyHz * Math.pow(2.0, 1.0 / 24.0)).coerceAtMost(40_000.0),
            label = source.label?.let { "$it copy" },
            layoutPosition = null,
        )
        val edited = editor.workingPreset.copy(
            bandLayout = editor.workingPreset.bandLayout?.copy(
                mode = com.tanos.inami.model.EqualizerBandLayoutMode.CUSTOM,
                preferredBandCount = editor.workingPreset.bands.count(EqualizerBand::isSimpleCompatible) +
                    if (copy.isSimpleCompatible()) 1 else 0,
                spacing = com.tanos.inami.model.EqualizerBandSpacing.CUSTOM,
            ),
            bands = EqualizerAutomaticQ.apply((editor.workingPreset.bands + copy).sortedBy(EqualizerBand::frequencyHz)),
        )
        commitWorkingPreset(edited, selectedBandId = copy.id, message = "Band duplicated")
    }

    fun resetBand(bandId: String) {
        updateBand(bandId) { band ->
            band.copy(
                enabled = true,
                gainDb = if (band.type.supportsGainControl()) 0.0 else band.gainDb,
                q = if (band.qBehavior == BandQBehavior.MANUAL) 1.0 else band.q,
            )
        }
    }

    fun resetAllGains() {
        val editor = editorState.value
        val edited = editor.workingPreset.copy(
            bands = editor.workingPreset.bands.map { band ->
                if (band.type.supportsGainControl()) band.copy(gainDb = 0.0) else band
            },
        )
        commitWorkingPreset(edited, message = "All gains reset")
    }

    fun applyBandLayout(request: EqualizerBandLayoutRequest) {
        val base = editorState.value.workingPreset
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                EqualizerCurveFitter.applyLayout(base, request) { index -> "layout:${UUID.randomUUID()}:$index" }
            }
            if (!editorState.value.workingPreset.hasSameConfigurationAs(base)) {
                editorState.value = editorState.value.copy(editorMessage = "Layout was not applied because the draft changed.")
                return@launch
            }
            commitWorkingPreset(
                result.preset.validated(),
                selectedBandId = result.preset.bands.firstOrNull(EqualizerBand::isSimpleCompatible)?.id,
                message = result.warnings.firstOrNull() ?: "Curve preserved",
                rmsErrorDb = result.rmsErrorDb,
                maximumErrorDb = result.maximumErrorDb,
            )
        }
    }

    fun applyDrawnCurve(points: List<EqualizerCurvePoint>, commitUndo: Boolean) {
        if (points.size < 2) return
        val base = editorState.value.workingPreset
        val smoothed = smoothDrawnCurve(points, editorState.value.drawSmoothing)
        drawFitJob?.cancel()
        drawFitJob = viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                EqualizerCurveFitter.fitDrawnCurve(base, smoothed)
            }
            if (editorState.value.graphTool != EqualizerGraphTool.DRAW && !commitUndo) return@launch
            val editor = editorState.value
            val undoBase = editor.continuousEditStart ?: base
            editorState.value = editor.copy(
                workingPreset = result.preset.validated(),
                undoStack = if (commitUndo) {
                    (editor.undoStack + undoBase).takeLast(MAX_EDITOR_UNDO)
                } else {
                    editor.undoStack
                },
                continuousEditStart = if (commitUndo) null else editor.continuousEditStart,
                curveFitRmsErrorDb = result.rmsErrorDb,
                curveFitMaximumErrorDb = result.maximumErrorDb,
                editorMessage = result.warnings.firstOrNull(),
            )
            applyListeningComparison(throttled = !commitUndo)
            drawFitJob = null
        }
    }

    fun startListeningLab() {
        if (listeningControl.value.active) return
        listeningControl.value = listeningControl.value.copy(active = true)
        analyzer.setAudition(true, uiState.value.settings.levelMatchEnabled)
        applyListeningComparison()
    }

    fun finishListeningLab(returnPreviousSong: Boolean = true) {
        if (returnPreviousSong) restorePlaybackSnapshot() else playbackSnapshot = null
        listeningControl.value = ListeningControlState()
        analyzer.setAudition(false, false)
        runtime.clearAuditionOverride()
    }

    fun selectComparison(comparison: ListeningComparison) {
        listeningControl.value = listeningControl.value.copy(comparison = comparison)
        applyListeningComparison()
    }

    fun playPause() {
        if (playerController.state.value.isPlaying) playerController.pause() else playerController.play()
    }

    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs.coerceAtLeast(0L))

    fun chooseListeningSong(song: Song) {
        if (playbackSnapshot == null) playbackSnapshot = playerController.state.value.toSnapshot()
        playerController.setQueue(listOf(song.toSpec()), 0)
        playerController.play()
        listeningControl.value = listeningControl.value.copy(temporarySongActive = true)
    }

    fun keepListeningSong() {
        playbackSnapshot = null
        listeningControl.value = listeningControl.value.copy(temporarySongActive = false)
    }

    fun returnToPreviousSong() {
        restorePlaybackSnapshot()
        listeningControl.value = listeningControl.value.copy(temporarySongActive = false)
    }

    fun setLoopEnabled(enabled: Boolean) {
        val playback = playerController.state.value
        val start = playerController.positionState.value.positionMs.coerceAtLeast(0L)
        val end = (start + 15_000L).coerceAtMost(playback.durationMs).coerceAtLeast(start + 1_000L)
        listeningControl.value = listeningControl.value.copy(
            loopEnabled = enabled,
            loopStartMs = if (enabled) start else 0L,
            loopEndMs = if (enabled) end else 0L,
        )
    }

    fun setLoopRange(startMs: Long, endMs: Long) {
        val duration = playerController.state.value.durationMs.coerceAtLeast(1_000L)
        val safeStart = startMs.coerceIn(0L, duration - 1_000L)
        val safeEnd = endMs.coerceIn(safeStart + 1_000L, duration)
        listeningControl.value = listeningControl.value.copy(loopStartMs = safeStart, loopEndMs = safeEnd)
    }

    fun previewImport(uri: Uri) = launchAction {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: uri.lastPathSegment ?: "Imported preset"
        val bytes = resolver.openInputStream(uri)?.use(::readBounded) ?: error("Unable to open preset")
        ioState.value = EqualizerIoState(importPreview = importExportManager.previewImport(name, bytes))
    }

    fun saveImport() = launchAction {
        val preview = ioState.value.importPreview ?: return@launchAction
        val saved = importExportManager.saveImport(preview)
        val draftKept = editorState.value.isDirty
        if (saved.isNotEmpty() && !draftKept) repository.activatePreset(saved.first())
        ioState.value = EqualizerIoState(
            message = "Imported ${saved.size} preset${if (saved.size == 1) "" else "s"}." +
                if (draftKept) " Current unsaved changes were kept." else "",
        )
    }

    fun dismissImportPreview() {
        ioState.value = ioState.value.copy(importPreview = null)
    }

    fun prepareExport(format: EqualizerExportFormat) = launchAction {
        val editor = editorState.value
        val document = importExportManager.exportPreset(editor.workingPreset, format)
        // Android can end the app while the file picker is open, and the unsaved preset with it.
        savedState[KEY_EXPORT_NAME] = document.displayName
        savedState[KEY_EXPORT_CONTENT] = document.content.takeIf { it.size <= MAX_SAVED_EXPORT_BYTES }
        ioState.value = ioState.value.copy(
            pendingExport = document,
            message = if (editor.isDirty) "Exporting current unsaved configuration" else null,
        )
    }

    fun cancelExport() {
        forgetSavedExport()
        ioState.value = ioState.value.copy(pendingExport = null)
    }

    fun writeExport(uri: Uri) = launchAction {
        val document = ioState.value.pendingExport
        val name = document?.displayName ?: savedState[KEY_EXPORT_NAME]
        val content = document?.content ?: savedState[KEY_EXPORT_CONTENT]
        val written = withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            runCatching { checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(checkNotNull(content)) } }
                .onFailure { resolver.removeIfEmpty(uri) }
                .isSuccess
        }
        if (!written) error("The preset couldn't be exported. Try again.")
        forgetSavedExport()
        ioState.value = EqualizerIoState(message = "Exported $name.")
    }

    private fun forgetSavedExport() {
        savedState.remove<String>(KEY_EXPORT_NAME)
        savedState.remove<ByteArray>(KEY_EXPORT_CONTENT)
    }

    fun copyCurrentConfigurationToAssignment(
        targetType: EqualizerAssignmentTargetType,
        targetKey: String,
    ) = launchAction {
        val editor = editorState.value
        repository.assignConfiguration(
            targetType = targetType,
            targetKey = targetKey.trim(),
            configuration = editor.workingPreset,
            sourcePresetId = editor.sourcePresetId,
            sourcePresetName = editor.savedBaseline.name,
        )
        ioState.value = ioState.value.copy(message = "Configuration copied")
    }

    fun setAssignmentEnabled(assignment: EqualizerAssignment, enabled: Boolean) =
        launchAction { repository.setAssignmentEnabled(assignment.id, enabled) }

    fun removeAssignment(assignment: EqualizerAssignment) =
        launchAction { repository.removeAssignment(assignment.targetType, assignment.targetKey) }

    private suspend fun activatePresetNow(id: String) {
        val preset = repository.presets.first().firstOrNull { it.id == id }
            ?: error("Unknown equalizer preset: $id")
        repository.activatePreset(id)
        editorState.value = EqualizerEditorState.fromPreset(preset)
        applyListeningComparison()
    }

    private fun separateSimpleFrequency(
        requestedHz: Double,
        bands: List<EqualizerBand>,
    ): Double {
        val gapRatio = Math.pow(2.0, 1.0 / 48.0)
        var frequency = requestedHz.coerceIn(10.0, 40_000.0)
        repeat(3) {
            val collision = bands
                .filter(EqualizerBand::isSimpleCompatible)
                .minByOrNull { band -> kotlin.math.abs(kotlin.math.ln(frequency / band.frequencyHz)) }
                ?.takeIf { band -> kotlin.math.abs(kotlin.math.log2(frequency / band.frequencyHz)) < 1.0 / 48.0 }
                ?: return@repeat
            frequency = if (frequency >= collision.frequencyHz) {
                collision.frequencyHz * gapRatio
            } else {
                collision.frequencyHz / gapRatio
            }.coerceIn(10.0, 40_000.0)
        }
        return frequency
    }

    private fun commitWorkingPreset(
        preset: EqualizerPreset,
        selectedBandId: String? = editorState.value.selectedBandId,
        message: String? = null,
        rmsErrorDb: Double? = editorState.value.curveFitRmsErrorDb,
        maximumErrorDb: Double? = editorState.value.curveFitMaximumErrorDb,
    ) {
        val editor = editorState.value
        val changed = !preset.hasSameConfigurationAs(editor.workingPreset)
        val undo = if (changed && editor.continuousEditStart == null) {
            (editor.undoStack + editor.workingPreset).takeLast(MAX_EDITOR_UNDO)
        } else {
            editor.undoStack
        }
        editorState.value = editor.copy(
            workingPreset = preset,
            selectedBandId = selectedBandId?.takeIf { id -> preset.bands.any { it.id == id } }
                ?: preset.bands.firstOrNull()?.id,
            soloBandId = editor.soloBandId?.takeIf { id -> preset.bands.any { it.id == id } },
            undoStack = undo,
            curveFitRmsErrorDb = rmsErrorDb,
            curveFitMaximumErrorDb = maximumErrorDb,
            editorMessage = message,
        )
        applyListeningComparison(throttled = editor.continuousEditStart != null)
    }

    private fun smoothDrawnCurve(
        points: List<EqualizerCurvePoint>,
        smoothing: EqualizerDrawSmoothing,
    ): List<EqualizerCurvePoint> {
        val sorted = points
            .filter { it.frequencyHz.isFinite() && it.gainDb.isFinite() && it.frequencyHz > 0.0 }
            .sortedBy(EqualizerCurvePoint::frequencyHz)
        if (sorted.size < 2) return sorted
        val existing = EqualizerCurveFitter.samplePreset(editorState.value.workingPreset, pointCount = 192)
        val first = sorted.first().frequencyHz
        val last = sorted.last().frequencyHz
        val resampled = existing.map { point ->
            if (point.frequencyHz !in first..last) point else {
                val upperIndex = sorted.indexOfFirst { it.frequencyHz >= point.frequencyHz }.coerceAtLeast(1)
                val upper = sorted[upperIndex.coerceAtMost(sorted.lastIndex)]
                val lower = sorted[(upperIndex - 1).coerceAtLeast(0)]
                val denominator = kotlin.math.ln(upper.frequencyHz / lower.frequencyHz).takeUnless { kotlin.math.abs(it) < 1e-9 }
                val fraction = denominator?.let {
                    kotlin.math.ln(point.frequencyHz / lower.frequencyHz) / it
                } ?: 0.0
                point.copy(gainDb = lower.gainDb + (upper.gainDb - lower.gainDb) * fraction.coerceIn(0.0, 1.0))
            }
        }
        val radius = when (smoothing) {
            EqualizerDrawSmoothing.LOW -> 1
            EqualizerDrawSmoothing.MEDIUM -> 3
            EqualizerDrawSmoothing.HIGH -> 6
        }
        return resampled.mapIndexed { index, point ->
            val window = resampled.subList((index - radius).coerceAtLeast(0), (index + radius + 1).coerceAtMost(resampled.size))
            point.copy(gainDb = window.map(EqualizerCurvePoint::gainDb).average())
        }
    }

    private fun applyListeningComparison(throttled: Boolean = false) {
        if (!throttled) {
            runtimeUpdateJob?.cancel()
            runtimeUpdateJob = null
            applyListeningComparisonNow()
            return
        }
        val elapsed = System.currentTimeMillis() - lastRuntimeUpdateAt
        if (elapsed >= RUNTIME_UPDATE_INTERVAL_MS) {
            applyListeningComparisonNow()
            return
        }
        if (runtimeUpdateJob?.isActive == true) return
        runtimeUpdateJob = viewModelScope.launch {
            delay(RUNTIME_UPDATE_INTERVAL_MS - elapsed)
            applyListeningComparisonNow()
            runtimeUpdateJob = null
        }
    }

    private fun applyListeningComparisonNow() {
        lastRuntimeUpdateAt = System.currentTimeMillis()
        val editor = editorState.value
        when (listeningControl.value.comparison) {
            ListeningComparison.ORIGINAL -> runtime.setAuditionOverride(BuiltInEqualizerPresets.flat, false)
            ListeningComparison.A -> {
                val audition = editor.soloBandId?.let { soloId ->
                    editor.workingPreset.copy(
                        bands = editor.workingPreset.bands.map { it.copy(enabled = it.id == soloId && it.enabled) },
                    )
                } ?: editor.workingPreset
                runtime.setAuditionOverride(audition, true)
            }
            ListeningComparison.B -> runtime.setAuditionOverride(editor.savedBaseline, true)
        }
    }

    private fun restorePlaybackSnapshot() {
        val snapshot = playbackSnapshot ?: return
        playbackSnapshot = null
        if (snapshot.queue.isNotEmpty()) {
            playerController.setQueue(snapshot.queue, snapshot.index.coerceIn(snapshot.queue.indices))
            playerController.seekTo(snapshot.positionMs)
            playerController.setRepeatMode(snapshot.repeatMode)
            playerController.setShuffleEnabled(snapshot.shuffleEnabled)
            if (snapshot.playing) playerController.play() else playerController.pause()
        }
    }

    private fun PlaybackState.toSnapshot() = PlaybackSnapshot(
        queue = queue.map { it.toSpec() },
        index = currentIndex.coerceAtLeast(0),
        positionMs = positionMs,
        playing = isPlaying,
        repeatMode = repeatMode,
        shuffleEnabled = shuffleEnabled,
    )

    private fun Song.toSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        source = source,
        mimeType = mimeType,
        sourceUrl = streamSourceUrl,
        sourceBackend = streamSourceBackend?.name,
    )

    private fun readBounded(input: java.io.InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            require(total <= MAX_IMPORT_BYTES) { "Preset exceeds 4 MiB limit" }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun updateSettings(transform: EqualizerAppSettings.() -> EqualizerAppSettings) {
        launchAction { settingsRepository.setEqualizer(transform(uiState.value.settings)) }
    }

    private fun launchAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            actionError.value = null
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                actionError.value = error.message ?: "Equalizer action failed"
            }
        }
    }

    override fun onCleared() {
        finishListeningLab(returnPreviousSong = true)
        super.onCleared()
    }

    private companion object {
        const val MAX_IMPORT_BYTES = 4 * 1024 * 1024

        /** Saved state shares a small space with the rest of the app. */
        const val MAX_SAVED_EXPORT_BYTES = 64 * 1024
        const val KEY_EXPORT_NAME = "exportName"
        const val KEY_EXPORT_CONTENT = "exportContent"
    }
}
