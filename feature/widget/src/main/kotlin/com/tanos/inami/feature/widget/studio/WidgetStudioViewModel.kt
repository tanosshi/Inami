package com.tanos.inami.feature.widget.studio

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.feature.widget.data.WidgetStudioRepository
import com.tanos.inami.feature.widget.data.WidgetStudioState
import com.tanos.inami.feature.widget.glance.WidgetReceivers
import com.tanos.inami.feature.widget.glance.ui.SampleSnapshot
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetFamily
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.model.WidgetStyle
import com.tanos.inami.feature.widget.model.newStyleId
import com.tanos.inami.feature.widget.render.WidgetArtwork
import com.tanos.inami.feature.widget.sync.WidgetSyncEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface EditTarget {
    data class Widget(val appWidgetId: Int) : EditTarget
    data class Preset(val id: String) : EditTarget
}

data class EditorState(
    val target: EditTarget,
    val style: WidgetStyle,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val saving: Boolean = false,
    /** A copy of a built-in look that becomes a look of its own with the first change. */
    val draft: Boolean = false,
)

/** What stands on the stage of the widgets page. A null [lookId] is the first look of the size. */
data class StagePick(val family: WidgetFamily = WidgetFamily.LARGE, val lookId: String? = null)

sealed interface StudioScreen {
    data object Home : StudioScreen
    data class Chooser(val appWidgetId: Int) : StudioScreen
    data object Editor : StudioScreen
}

@HiltViewModel
class WidgetStudioViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val appScope: CoroutineScope,
    private val repository: WidgetStudioRepository,
    private val engine: WidgetSyncEngine,
    val artwork: WidgetArtwork,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    val studio: StateFlow<WidgetStudioState> =
        repository.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WidgetStudioState())

    val snapshot: StateFlow<NowPlayingSnapshot> = engine.snapshot

    val installed: StateFlow<Map<Int, WidgetFamily>> = engine.installedWidgets

    private val mutableEditor = MutableStateFlow<EditorState?>(null)
    val editor: StateFlow<EditorState?> = mutableEditor.asStateFlow()

    private val mutableScreen = MutableStateFlow<StudioScreen>(StudioScreen.Home)
    val screen: StateFlow<StudioScreen> = mutableScreen.asStateFlow()

    private val mutableMessages = MutableSharedFlow<StudioMessage>(extraBufferCapacity = 4)
    val messages: SharedFlow<StudioMessage> = mutableMessages.asSharedFlow()

    private val mutablePick = MutableStateFlow(
        StagePick(
            WidgetFamily.entries.firstOrNull { it.name == savedState.get<String>(KEY_STAGE_FAMILY) } ?: WidgetFamily.LARGE,
            savedState[KEY_STAGE_LOOK],
        ),
    )
    val pick: StateFlow<StagePick> = mutablePick.asStateFlow()

    private val undoStack = ArrayDeque<WidgetStyle>()
    private val redoStack = ArrayDeque<WidgetStyle>()
    private var saveJob: Job? = null
    private var applyJob: Job? = null
    private val mutableApplying = MutableStateFlow(false)
    private var editorReturn: StudioScreen = StudioScreen.Home

    private var lastEditAt = 0L

    init {
        engine.onWidgetsChanged()
        restoreEditor()
    }

    fun openConfigure(appWidgetId: Int) {
        if (mutableScreen.value is StudioScreen.Chooser || mutableScreen.value == StudioScreen.Editor) return
        viewModelScope.launch {
            repository.ensureInstances(mapOf(appWidgetId to WidgetReceivers.familyOf(context, appWidgetId)))
            engine.onWidgetsChanged()
            mutableScreen.value = StudioScreen.Chooser(appWidgetId)
        }
    }

    fun openWidget(appWidgetId: Int) {
        viewModelScope.launch {
            val style = repository.styleFor(appWidgetId, WidgetReceivers.familyOf(context, appWidgetId))
            beginEditing(EditTarget.Widget(appWidgetId), style)
        }
    }

    fun openPreset(preset: WidgetStyle) {
        if (WidgetPresets.isBuiltIn(preset.id)) {
            duplicate(preset)
        } else {
            beginEditing(EditTarget.Preset(preset.id), preset)
        }
    }

    /** Nothing is saved yet: having a look around in the editor leaves no copy behind. */
    private fun duplicate(base: WidgetStyle) {
        val copy = base.copy(id = newStyleId(), name = copyName(base))
        beginEditing(EditTarget.Preset(copy.id), copy, draft = true)
    }

    fun pickFamily(family: WidgetFamily) = pickOnStage(StagePick(family))

    fun pickLook(look: WidgetStyle) = pickOnStage(StagePick(look.layout.family, look.id))

    private fun pickOnStage(pick: StagePick) {
        mutablePick.value = pick
        savedState[KEY_STAGE_FAMILY] = pick.family.name
        savedState[KEY_STAGE_LOOK] = pick.lookId
    }

    /** True while a picked look is still being written; Done waits for it so a quick exit never drops the choice. */
    val applying: StateFlow<Boolean> = mutableApplying.asStateFlow()

    fun applyToWidget(appWidgetId: Int, style: WidgetStyle) {
        val previous = applyJob
        mutableApplying.value = true
        // App scope: the configure activity may finish the moment Done is tapped, and the pick must still land.
        val job = appScope.launch(start = CoroutineStart.LAZY) {
            previous?.join()
            repository.setInstanceStyle(appWidgetId, style.copy(name = ""))
            engine.requestPush()
            val target = mutableEditor.value?.target
            if (target is EditTarget.Widget && target.appWidgetId == appWidgetId) {
                mutableEditor.update { it?.copy(style = style.copy(id = WidgetStudioRepository.instanceStyleId(appWidgetId), name = "")) }
            }
            mutableMessages.tryEmit(StudioMessage.Applied(style.displayName()))
        }
        applyJob = job
        job.invokeOnCompletion { if (applyJob === job) mutableApplying.value = false }
        job.start()
    }

    fun customizeWidget(appWidgetId: Int) {
        editorReturn = mutableScreen.value
        openWidget(appWidgetId)
    }

    fun edit(transform: (WidgetStyle) -> WidgetStyle) {
        val current = mutableEditor.value ?: return
        val next = transform(current.style)
        if (next == current.style) return
        val now = SystemClock.uptimeMillis()
        if (now - lastEditAt > COALESCE_MS || undoStack.isEmpty()) undoStack.addLast(current.style)
        lastEditAt = now
        if (undoStack.size > UNDO_LIMIT) undoStack.removeFirst()
        redoStack.clear()
        mutableEditor.value = current.copy(style = next, canUndo = true, canRedo = false, saving = true, draft = false)
        scheduleSave()
    }

    fun undo() = step(from = undoStack, to = redoStack)

    fun redo() = step(from = redoStack, to = undoStack)

    fun resetToLayoutDefault() = edit { style ->
        WidgetPresets.defaultFor(style.layout).copy(id = style.id, name = style.name)
    }

    fun saveAsPreset(name: String) {
        val style = mutableEditor.value?.style ?: return
        viewModelScope.launch {
            repository.savePreset(style.copy(id = newStyleId(), name = name.ifBlank { copyName(style) }))
            mutableMessages.tryEmit(StudioMessage.PresetSaved(name))
        }
    }

    fun closeEditor() {
        flushSave()
        mutableEditor.value?.takeIf { it.target is EditTarget.Preset && !it.draft }?.let { pickLook(it.style) }
        mutableEditor.value = null
        savedState.remove<String>(KEY_EDIT_TARGET)
        undoStack.clear()
        redoStack.clear()
        mutableScreen.value = editorReturn
        editorReturn = StudioScreen.Home
    }

    fun finishChooser(onDone: () -> Unit) {
        viewModelScope.launch {
            applyJob?.join()
            onDone()
        }
    }

    fun closeChooser() {
        mutableScreen.value = StudioScreen.Home
    }

    fun deletePreset(style: WidgetStyle) {
        viewModelScope.launch {
            repository.deletePreset(style.id)
            mutableMessages.tryEmit(StudioMessage.Deleted(style))
        }
    }

    fun restore(styleId: String) {
        viewModelScope.launch { repository.restore(styleId) }
    }

    fun deleteForever(styleId: String) {
        viewModelScope.launch { repository.deleteForever(styleId) }
    }

    fun emptyTrash() {
        viewModelScope.launch { repository.emptyTrash() }
    }

    fun setProgressRefresh(seconds: Int) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(progressRefreshSec = seconds) }
            engine.requestPush()
        }
    }

    fun setLivePreview(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(livePreview = enabled) } }
    }

    fun pin(family: WidgetFamily, style: WidgetStyle) {
        viewModelScope.launch {
            val receiver = WidgetReceivers.byFamily.getValue(family)
            val manager = GlanceAppWidgetManager(context)
            val supported = AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true
            val requested = supported && manager.requestPinGlanceAppWidget(
                receiver = receiver,
                preview = StylePreviewWidget(style, previewSnapshot(), artwork),
                successCallback = WidgetPinReceiver.callback(context, style),
            )
            mutableMessages.tryEmit(if (requested) StudioMessage.PinRequested else StudioMessage.PinUnsupported)
        }
    }

    fun previewSnapshot(): NowPlayingSnapshot = snapshot.value.takeIf { it.hasMedia } ?: SampleSnapshot

    fun previewSize(target: EditTarget?, family: WidgetFamily): DpSize {
        if (target is EditTarget.Widget) {
            val options = AppWidgetManager.getInstance(context)?.getAppWidgetOptions(target.appWidgetId)
            val width = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0
            val height = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
            if (width > 0 && height > 0) return DpSize(width.dp, height.dp)
        }
        val typical = family.typicalSize()
        val available = (context.resources.configuration.screenWidthDp - LAUNCHER_MARGIN_DP).dp
        return if (available < typical.width) DpSize(available, typical.height) else typical
    }

    private fun beginEditing(target: EditTarget, style: WidgetStyle, draft: Boolean = false) {
        flushSave()
        undoStack.clear()
        redoStack.clear()
        mutableEditor.value = EditorState(target, style, draft = draft)
        savedState[KEY_EDIT_TARGET] = target.encode()
        if (mutableScreen.value != StudioScreen.Editor) {
            if (editorReturn == StudioScreen.Home) editorReturn = mutableScreen.value
            mutableScreen.value = StudioScreen.Editor
        }
    }

    private fun step(from: ArrayDeque<WidgetStyle>, to: ArrayDeque<WidgetStyle>) {
        val current = mutableEditor.value ?: return
        val previous = from.removeLastOrNull() ?: return
        lastEditAt = 0L
        to.addLast(current.style)
        mutableEditor.value = current.copy(style = previous, canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty(), saving = true)
        scheduleSave()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DEBOUNCE_MS)
            mutableEditor.value?.let { persist(it) }
        }
    }

    private fun flushSave() {
        val pending = saveJob?.isActive == true
        saveJob?.cancel()
        saveJob = null
        val state = mutableEditor.value
        if (pending && state != null) appScope.launch { persist(state) }
    }

    private suspend fun persist(state: EditorState) {
        when (val target = state.target) {
            is EditTarget.Widget -> {
                repository.setInstanceStyle(target.appWidgetId, state.style)
                engine.requestPush()
            }
            is EditTarget.Preset -> repository.savePreset(state.style)
        }
        mutableEditor.update { current -> if (current?.style == state.style) current.copy(saving = false) else current }
    }

    private fun restoreEditor() {
        val encoded = savedState.get<String>(KEY_EDIT_TARGET) ?: return
        viewModelScope.launch {
            when (val target = decodeTarget(encoded)) {
                is EditTarget.Widget -> openWidget(target.appWidgetId)
                is EditTarget.Preset -> repository.snapshot().presets.firstOrNull { it.id == target.id }?.let { beginEditing(target, it) }
                null -> Unit
            }
        }
    }

    private fun copyName(style: WidgetStyle): String = "${style.displayName()} copy"

    override fun onCleared() {
        flushSave()
        super.onCleared()
    }

    private companion object {
        const val LAUNCHER_MARGIN_DP = 40
        const val KEY_EDIT_TARGET = "edit_target"
        const val KEY_STAGE_FAMILY = "stage_family"
        const val KEY_STAGE_LOOK = "stage_look"
        const val UNDO_LIMIT = 60
        const val SAVE_DEBOUNCE_MS = 250L
        const val COALESCE_MS = 600L

        fun EditTarget.encode(): String = when (this) {
            is EditTarget.Widget -> "w:$appWidgetId"
            is EditTarget.Preset -> "p:$id"
        }

        fun decodeTarget(value: String): EditTarget? = when {
            value.startsWith("w:") -> value.removePrefix("w:").toIntOrNull()?.let(EditTarget::Widget)
            value.startsWith("p:") -> EditTarget.Preset(value.removePrefix("p:"))
            else -> null
        }
    }
}

sealed interface StudioMessage {
    data class Deleted(val style: WidgetStyle) : StudioMessage
    data class PresetSaved(val name: String) : StudioMessage
    data class Applied(val name: String) : StudioMessage
    data object PinRequested : StudioMessage
    data object PinUnsupported : StudioMessage
}

fun WidgetFamily.typicalSize(): DpSize = when (this) {
    WidgetFamily.SQUARE -> DpSize(170.dp, 170.dp)
    WidgetFamily.WIDE -> DpSize(340.dp, 84.dp)
    WidgetFamily.LARGE -> DpSize(340.dp, 170.dp)
    WidgetFamily.TALL -> DpSize(340.dp, 270.dp)
}
