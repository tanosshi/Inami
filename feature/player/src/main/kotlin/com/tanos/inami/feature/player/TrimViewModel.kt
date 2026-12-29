package com.tanos.inami.feature.player

import kotlinx.coroutines.flow.update
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SongTrimRepository
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongTrim
import com.tanos.inami.playback.analysis.WaveformData
import com.tanos.inami.playback.analysis.WaveformRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TrimEdge { START, END }

data class TrimUiState(
    val song: Song? = null,
    /** 0 until the length of the whole song is known. */
    val durationMs: Long = 0L,
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val remembered: Boolean = false,
    /** The song that was being trimmed is no longer the one playing. */
    val songLeft: Boolean = false,
    /** The last change to what is remembered didn't reach the database. */
    val saveFailed: Boolean = false,
) {
    val lengthKnown: Boolean get() = durationMs > 0L
    val tooShort: Boolean get() = lengthKnown && durationMs < 2 * SongTrim.MIN_LENGTH_MS
    val editable: Boolean get() = lengthKnown && !tooShort
    val trimmed: Boolean get() = startMs > 0L || endMs < durationMs
    val maxStartMs: Long get() = endMs - SongTrim.MIN_LENGTH_MS
    val minEndMs: Long get() = startMs + SongTrim.MIN_LENGTH_MS

    /** Moves the edges that changed; one edge stops short of the other instead of pushing it. */
    fun movedTo(start: Long, end: Long): TrimUiState = copy(
        startMs = if (start == startMs) startMs else start.coerceIn(0L, maxStartMs),
        endMs = if (end == endMs) endMs else end.coerceIn(minEndMs, durationMs),
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TrimViewModel @Inject constructor(
    private val playerController: PlayerController,
    private val trims: SongTrimRepository,
    waveforms: WaveformRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(TrimUiState())
    val state: StateFlow<TrimUiState> = _state.asStateFlow()

    val waveform: StateFlow<WaveformData?> = _state.map { it.song }
        .distinctUntilChanged { old, new -> old?.id == new?.id }
        .flatMapLatest { song -> if (song == null) flowOf(null) else waveforms.waveformFor(song) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), null)

    val positionMs: StateFlow<Long> = playerController.positionState.map { it.positionMs }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playerController.positionState.value.positionMs)

    init {
        viewModelScope.launch {
            trims.failures.collect { songId ->
                _state.update {
                    if (it.song?.id == songId) it.copy(remembered = songId in trims.saved.value, saveFailed = true) else it
                }
            }
        }
    }

    private var watchJob: Job? = null
    private var commitJob: Job? = null

    fun open() {
        val song = playerController.state.value.currentSong
        if (song == null) {
            _state.value = TrimUiState(songLeft = true)
            return
        }
        val trim = trims.trims.value[song.id]
        // With the end cut off the player only knows the shorter length.
        val duration = trim?.durationMs ?: playerController.state.value.durationMs.takeIf { it > 0L } ?: song.durationMs
        _state.value = TrimUiState(
            song = song,
            durationMs = duration.coerceAtLeast(0L),
            startMs = trim?.startMs ?: 0L,
            endMs = trim?.endMs ?: duration.coerceAtLeast(0L),
            remembered = song.id in trims.saved.value,
        )
        trims.setEditing(song.id)
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            playerController.state.map { it.currentSong?.id to it.durationMs }.distinctUntilChanged().collect { (id, length) ->
                val now = _state.value
                when {
                    id != song.id -> _state.value = now.copy(songLeft = true)
                    !now.lengthKnown && length > 0L -> _state.value = now.copy(durationMs = length, endMs = length)
                }
            }
        }
    }

    fun close() {
        watchJob?.cancel()
        if (commitJob?.isActive == true) commit()
        trims.setEditing(null)
    }

    /** Only moves the handles; [commit] makes it heard. */
    fun slide(startMs: Long, endMs: Long) {
        commitJob?.cancel()
        _state.value.takeIf { it.editable }?.let { _state.value = it.movedTo(startMs, endMs) }
    }

    fun step(edge: TrimEdge, steps: Int) {
        val now = _state.value
        place(edge, (if (edge == TrimEdge.START) now.startMs else now.endMs) + steps * STEP_MS)
    }

    fun placeAtPlayhead(edge: TrimEdge) = place(edge, playerController.positionState.value.positionMs)

    private fun place(edge: TrimEdge, positionMs: Long) {
        val now = _state.value
        if (edge == TrimEdge.START) slide(positionMs, now.endMs) else slide(now.startMs, positionMs)
        // Several taps in a row are heard once, at the end.
        commitJob = viewModelScope.launch {
            delay(STEP_SETTLE_MS)
            commit()
        }
    }

    fun remember(remember: Boolean) {
        _state.value = _state.value.copy(remembered = remember)
        commit()
    }

    fun reset() {
        _state.value = _state.value.let { it.copy(startMs = 0L, endMs = it.durationMs) }
        commit()
    }

    fun commit() {
        commitJob?.cancel()
        val now = _state.value
        val song = now.song ?: return
        if (!now.editable) return
        val trim = SongTrim.of(now.startMs, now.endMs, now.durationMs)
        _state.value = now.copy(remembered = now.remembered && trim != null, saveFailed = false)
        trims.set(song.id, trim, remember = now.remembered)
    }

    override fun onCleared() = trims.setEditing(null)

    private companion object {
        const val STEP_MS = 100L
        const val STEP_SETTLE_MS = 450L
    }
}
