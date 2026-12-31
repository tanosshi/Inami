package com.tanos.inami.feature.shell.lyricseditor

import android.os.SystemClock
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.LyricsDocument
import com.tanos.inami.data.FileWriteAccess
import com.tanos.inami.data.LyricsEditRepository
import com.tanos.inami.data.LyricsSidecar
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class LyricsEditorMode { WRITE, SYNC, ADJUST }

internal enum class LyricsEditorPhase { LOADING, READY, MISSING }

internal data class LyricsEditorState(
    val phase: LyricsEditorPhase = LyricsEditorPhase.LOADING,
    val title: String = "",
    val artist: String = "",
    val mode: LyricsEditorMode = LyricsEditorMode.WRITE,
    val document: LyricsDocument = LyricsDocument(),
    /** The line the next tap gives a time to; the number of lines once every line had its turn. */
    val syncLine: Int = 0,
    val changed: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** The stored lyrics are the person's own version already. */
    val edited: Boolean = false,
    val saveSheet: Boolean = false,
    val saving: Boolean = false,
    val besideSong: Boolean = false,
    val sidecar: LyricsSidecar? = null,
    val saveProblem: String? = null,
) {
    val canSave: Boolean get() = phase == LyricsEditorPhase.READY && changed && !document.isBlank && !saving
}

internal sealed interface LyricsEditorEvent {
    data class Message(val text: String) : LyricsEditorEvent
    data class AskAccess(val access: FileWriteAccess) : LyricsEditorEvent
    data object Saved : LyricsEditorEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class LyricsEditorViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val musicRepository: MusicRepository,
    private val lyrics: LyricsEditRepository,
    private val playback: LyricsEditorPlayback,
) : ViewModel() {

    private val _state = MutableStateFlow(LyricsEditorState())
    val state: StateFlow<LyricsEditorState> = _state.asStateFlow()

    private val _events = Channel<LyricsEditorEvent>(Channel.BUFFERED)
    val events: Flow<LyricsEditorEvent> = _events.receiveAsFlow()

    private val editedSongId = MutableStateFlow<Long?>(null)
    val player: StateFlow<EditorPlayback> = editedSongId.filterNotNull().flatMapLatest(playback::observe)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EditorPlayback())
    val position: StateFlow<PlaybackPositionState> = editedSongId.filterNotNull().flatMapLatest(playback::observePosition)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaybackPositionState())

    private val history = LyricsEditHistory(SystemClock::elapsedRealtime)
    private var song: Song? = null
    private var stored = LyricsDocument()
    private var loadJob: Job? = null
    private var playJob: Job? = null

    fun open(songId: Long) {
        if (editedSongId.value == songId) return
        editedSongId.value = songId
        // Taken before the provider below replaces it.
        val draft = savedState.get<android.os.Bundle>(DRAFT)
        savedState.setSavedStateProvider(DRAFT) {
            val current = _state.value
            bundleOf(
                DRAFT_TEXT to current.document.toLrc().takeIf { current.changed },
                DRAFT_MODE to current.mode.name,
                DRAFT_LINE to current.syncLine,
            )
        }
        viewModelScope.launch { lyrics.observeEdited(songId).collect { edited -> _state.update { it.copy(edited = edited) } } }
        loadJob = viewModelScope.launch {
            val found = musicRepository.observeSong(songId).first()
            if (found == null || found.source == SongSource.REMOTE) {
                _state.update { it.copy(phase = LyricsEditorPhase.MISSING) }
                return@launch
            }
            song = found
            _state.update { it.copy(title = found.title, artist = found.artist) }
            val text = readLyrics(found)
            ready(text)
            draft?.let { saved ->
                val mode = LyricsEditorMode.entries.firstOrNull { it.name == saved.getString(DRAFT_MODE) } ?: LyricsEditorMode.WRITE
                saved.getString(DRAFT_TEXT)?.let { apply(LyricsEditStep(LyricsDocument.parse(it), saved.getInt(DRAFT_LINE)), key = null) }
                setMode(mode)
            }
        }
    }

    private suspend fun readLyrics(song: Song): String? = try {
        lyrics.load(song)
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        _events.send(LyricsEditorEvent.Message("The lyrics couldn't be read. You can write new ones."))
        null
    }

    /** Stops waiting for lyrics that are still being looked up. */
    fun startEmpty() {
        if (_state.value.phase != LyricsEditorPhase.LOADING || song == null) return
        loadJob?.cancel()
        ready(null)
    }

    private fun ready(text: String?) {
        stored = LyricsDocument.parse(text)
        history.clear()
        _state.update {
            it.copy(
                phase = LyricsEditorPhase.READY,
                document = stored,
                syncLine = stored.firstUntimed(),
                changed = false,
                canUndo = false,
                canRedo = false,
            )
        }
    }

    fun setMode(mode: LyricsEditorMode) = _state.update {
        if (mode != LyricsEditorMode.WRITE && it.document.isBlank) return@update it
        val line = if (mode == LyricsEditorMode.SYNC && it.mode != mode) it.document.firstUntimed() else it.syncLine
        it.copy(mode = mode, syncLine = line)
    }

    fun setText(value: String) {
        val current = _state.value
        apply(LyricsEditStep(current.document.withText(value), current.syncLine), key = "text")
    }

    fun replaceAll(text: String) {
        val pasted = LyricsDocument.parse(text)
        if (pasted.isBlank) {
            _events.trySend(LyricsEditorEvent.Message("There is no text to paste. Copy the lyrics first."))
            return
        }
        apply(LyricsEditStep(pasted, pasted.firstUntimed()), key = null)
        if (pasted.isTimed) _events.trySend(LyricsEditorEvent.Message("Pasted with their times"))
    }

    fun tap(at: Long) {
        viewModelScope.launch {
            val now = playback.nowMs(at)
            val current = _state.value
            if (!player.value.running || current.syncLine !in current.document.lines.indices) return@launch
            val timed = current.document.timed(current.syncLine, now)
            apply(LyricsEditStep(timed, timed.nextSung(current.syncLine)), key = null)
        }
    }

    /** Back to the line before, a moment ahead of it, to tap it again. */
    fun stepBack() {
        val current = _state.value
        val line = (current.syncLine - 1 downTo 0).firstOrNull { current.document.lines[it].text.isNotBlank() } ?: return
        chooseSyncLine(line)
    }

    fun chooseSyncLine(line: Int) {
        val document = _state.value.document
        if (line !in document.lines.indices) return
        _state.update { it.copy(syncLine = line) }
        val known = document.lines[line].timeMs
            ?: document.lines.subList(0, line).lastOrNull { it.timeMs != null }?.timeMs
            ?: 0L
        playFrom((known - LEAD_IN_MS).coerceAtLeast(0L))
    }

    fun syncFromStart() {
        val document = _state.value.document
        apply(LyricsEditStep(document.withoutTimes(), document.nextSung(-1)), key = null)
        playFrom(0L)
    }

    fun nudge(lineId: Long, deltaMs: Long) {
        val current = _state.value
        val moved = current.document.nudged(lineId, deltaMs)
        if (moved === current.document) return
        apply(LyricsEditStep(moved, current.syncLine), key = "line$lineId")
    }

    fun placeNow(lineId: Long) {
        viewModelScope.launch {
            val now = playback.nowMs()
            val current = _state.value
            val moved = current.document.placed(lineId, now)
            apply(LyricsEditStep(moved, current.syncLine), key = null)
            if (moved.lines.firstOrNull { it.id == lineId }?.timeMs?.let { kotlin.math.abs(it - now) > LyricsDocument.STEP_MS } == true) {
                _events.send(LyricsEditorEvent.Message("A line stays between the lines around it"))
            }
        }
    }

    fun shiftAll(deltaMs: Long) {
        val current = _state.value
        apply(LyricsEditStep(current.document.shifted(deltaMs), current.syncLine), key = "all")
    }

    fun undo() {
        val current = _state.value
        history.undo(LyricsEditStep(current.document, current.syncLine))?.let(::show)
    }

    fun redo() {
        val current = _state.value
        history.redo(LyricsEditStep(current.document, current.syncLine))?.let(::show)
    }

    private fun apply(step: LyricsEditStep, key: String?) {
        val current = _state.value
        if (current.phase != LyricsEditorPhase.READY || current.saving || step.document == current.document) return
        history.push(LyricsEditStep(current.document, current.syncLine), key)
        show(step)
    }

    private fun show(step: LyricsEditStep) = _state.update {
        it.copy(
            document = step.document,
            syncLine = step.syncLine.coerceIn(0, step.document.lines.size),
            mode = if (step.document.isBlank) LyricsEditorMode.WRITE else it.mode,
            changed = !step.document.matches(stored),
            canUndo = history.canUndo,
            canRedo = history.canRedo,
        )
    }

    fun togglePlay() = play { playback.toggle(it) }

    fun playFrom(lyricsMs: Long) = play { playback.playFrom(it, lyricsMs) }

    fun rewind() = play { playback.playFrom(it, (playback.nowMs() - REWIND_MS).coerceAtLeast(0L)) }

    private fun play(block: suspend (Song) -> Unit) {
        val target = song ?: return
        playJob?.cancel()
        playJob = viewModelScope.launch { block(target) }
    }

    fun openSave() {
        val target = song ?: return
        if (!_state.value.canSave) return
        _state.update { it.copy(saveSheet = true, saveProblem = null) }
        viewModelScope.launch { _state.update { it.copy(sidecar = lyrics.sidecar(target)) } }
    }

    fun closeSave() = _state.update { if (it.saving) it else it.copy(saveSheet = false) }

    fun setBesideSong(on: Boolean) = _state.update { it.copy(besideSong = on, saveProblem = null) }

    fun save() {
        val current = _state.value
        val access = current.sidecar?.access.takeIf { current.besideSong }
        if (access != null) _events.trySend(LyricsEditorEvent.AskAccess(access)) else store()
    }

    fun onAccessResult(granted: Boolean) {
        val target = song ?: return
        viewModelScope.launch {
            val sidecar = lyrics.sidecar(target)
            _state.update { it.copy(sidecar = sidecar) }
            when {
                sidecar != null && sidecar.access == null -> store()
                granted && sidecar != null ->
                    _state.update { it.copy(saveProblem = "This song isn't in that folder. Pick \u201C${sidecar.folder}\u201D or a folder that holds it.") }
                else -> _state.update { it.copy(besideSong = false, saveProblem = "Without access, only Inami can keep these lyrics.") }
            }
        }
    }

    private fun store() {
        val target = song ?: return
        val current = _state.value
        if (!current.canSave) return
        _state.update { it.copy(saving = true, saveProblem = null) }
        viewModelScope.launch {
            try {
                val text = current.document.forSaving()
                val result = lyrics.save(target, text, besideSong = current.besideSong && current.sidecar != null)
                ready(text)
                _state.update { it.copy(saving = false, saveSheet = false) }
                if (result.fileWritten == false) {
                    _events.send(LyricsEditorEvent.Message("Saved in Inami. The file next to the song couldn't be written."))
                } else {
                    _events.send(LyricsEditorEvent.Saved)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _state.update { it.copy(saving = false, saveProblem = "Your lyrics couldn't be saved. Check the free space and try again.") }
            }
        }
    }

    fun restoreOriginal() {
        val target = song ?: return
        if (_state.value.saving) return
        _state.update { it.copy(phase = LyricsEditorPhase.LOADING) }
        loadJob = viewModelScope.launch {
            try {
                val result = lyrics.restoreOriginal(target)
                ready(result.lyrics)
                _state.update { it.copy(mode = LyricsEditorMode.WRITE) }
                _events.send(
                    LyricsEditorEvent.Message(
                        if (result.fileRestored == false) {
                            "The original is back in Inami. The file next to the song couldn't be changed, so you can try again here."
                        } else {
                            "The original lyrics are back"
                        },
                    ),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _state.update { it.copy(phase = LyricsEditorPhase.READY) }
                _events.send(LyricsEditorEvent.Message("The original lyrics couldn't be brought back"))
            }
        }
    }

    private companion object {
        const val LEAD_IN_MS = 2_000L
        const val REWIND_MS = 5_000L
        const val DRAFT = "lyrics_draft"
        const val DRAFT_TEXT = "text"
        const val DRAFT_MODE = "mode"
        const val DRAFT_LINE = "line"
    }
}

/** The first line with words but without a time; past the end when there is none. */
internal fun LyricsDocument.firstUntimed(): Int =
    lines.indexOfFirst { it.text.isNotBlank() && it.timeMs == null }.takeIf { it >= 0 } ?: lines.size

/** Empty rows separate verses and are never tapped. */
internal fun LyricsDocument.nextSung(after: Int): Int =
    (after + 1..lines.lastIndex).firstOrNull { lines[it].text.isNotBlank() } ?: lines.size
