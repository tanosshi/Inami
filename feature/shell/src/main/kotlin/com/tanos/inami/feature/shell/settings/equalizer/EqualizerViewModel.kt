package com.tanos.inami.feature.shell.settings.equalizer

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
import com.tanos.inami.model.EqualizerBand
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ListeningComparison { ORIGINAL, A, B }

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
    val spectrum: EqualizerSpectrumSnapshot,
    val meters: EqualizerAnalyzerMeters,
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
) : ViewModel() {
    private val actionError = MutableStateFlow<String?>(null)
    private val editorState = MutableStateFlow(EqualizerEditorState())
    private val listeningControl = MutableStateFlow(ListeningControlState())
    private val ioState = MutableStateFlow(EqualizerIoState())
    private var playbackSnapshot: PlaybackSnapshot? = null
    private var lastLoopSeekAt = 0L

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
        analyzer.spectrum,
        analyzer.meters,
        outputRouteMonitor.route,
    ) { playback, spectrum, meters, route -> ListeningSignals(playback, spectrum, meters, route) }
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
            spectrum = signals.spectrum,
            meters = signals.meters,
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
                "The selected preset could not be loaded. Flat was restored."
            } else {
                null
            },
        )
    }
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
            combine(playerController.state, listeningControl) { playback, listening -> playback to listening }
                .collect { (playback, listening) ->
                    val now = System.currentTimeMillis()
                    if (
                        listening.loopEnabled && listening.loopEndMs - listening.loopStartMs >= 1_000L &&
                        playback.positionMs >= listening.loopEndMs && now - lastLoopSeekAt >= 500L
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

    fun setUiMode(mode: EqualizerUiMode) = updateSettings { copy(uiMode = mode) }

    fun setListeningLabSize(size: ListeningLabSize) = updateSettings { copy(listeningLabSize = size) }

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

    fun updateBand(bandId: String, transform: (EqualizerBand) -> EqualizerBand) {
        val editor = editorState.value
        val edited = editor.workingPreset.copy(
            bands = editor.workingPreset.bands.map { band -> if (band.id == bandId) transform(band) else band },
        )
        editorState.value = editor.copy(workingPreset = edited)
        applyListeningComparison()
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
        val start = playback.positionMs.coerceAtLeast(0L)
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
        ioState.value = ioState.value.copy(
            pendingExport = importExportManager.exportPreset(editor.workingPreset, format),
            message = if (editor.isDirty) "Exporting current unsaved configuration" else null,
        )
    }

    fun cancelExport() {
        ioState.value = ioState.value.copy(pendingExport = null)
    }

    fun writeExport(uri: Uri) = launchAction {
        val document = ioState.value.pendingExport ?: return@launchAction
        context.contentResolver.openOutputStream(uri, "w")?.use { it.write(document.content) }
            ?: error("Unable to create export document")
        ioState.value = EqualizerIoState(message = "Exported ${document.displayName}.")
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

    private fun applyListeningComparison() {
        val editor = editorState.value
        when (listeningControl.value.comparison) {
            ListeningComparison.ORIGINAL -> runtime.setAuditionOverride(BuiltInEqualizerPresets.flat, false)
            ListeningComparison.A -> runtime.setAuditionOverride(editor.workingPreset, true)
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
    }
}
