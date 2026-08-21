package com.tanos.inami.feature.shell.settings

import com.tanos.inami.common.userMessage

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SortOrder
import com.tanos.inami.playback.analysis.BpmAnalyzer
import com.tanos.inami.playback.analysis.MetronomeEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.ceil

sealed interface BpmUiState {
    data object Picker : BpmUiState
    data class Analyzing(val song: Song, val progress: Float) : BpmUiState
    data class Ready(
        val song: Song,
        val result: BpmAnalyzer.Result,
        val metronomeOn: Boolean,
        val activeWindowIndex: Int,
    ) : BpmUiState
    data class Failed(val song: Song, val message: String) : BpmUiState
}

@HiltViewModel
class BpmPredictorViewModel @Inject constructor(
    musicRepository: MusicRepository,
    private val playerController: PlayerController,
    private val analyzer: BpmAnalyzer,
    private val metronome: MetronomeEngine,
) : ViewModel() {

    private val _state = MutableStateFlow<BpmUiState>(BpmUiState.Picker)
    val state: StateFlow<BpmUiState> = _state.asStateFlow()

    val searchQuery = MutableStateFlow("")

    val songs: StateFlow<List<Song>> =
        combine(
            musicRepository.observeSongs(SortOrder.TITLE_ASC).map { songs ->
                songs.filter { it.source == SongSource.LOCAL }
            },
            searchQuery,
        ) { songs, query ->
            if (query.isBlank()) songs
            else songs.filter { "${it.title} ${it.artist}".contains(query.trim(), ignoreCase = true) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var metronomeJob: Job? = null

    /** Playback position extrapolation anchor — state pushes are periodic, beats are not. */
    @Volatile
    private var anchor = Triple(0L, 0L, false)

    init {
        viewModelScope.launch {
            combine(playerController.state, playerController.positionState) { playback, position ->
                playback to position
            }.collect { (playback, position) ->
                anchor = Triple(position.positionMs, position.sampledAtElapsedRealtimeMs, playback.isPlaying)
                val ready = _state.value as? BpmUiState.Ready ?: return@collect
                val index = ready.result.windows.indexOfLast { window -> position.positionMs >= window.startMs }
                if (index != ready.activeWindowIndex && index >= 0) {
                    _state.value = ready.copy(activeWindowIndex = index)
                }
            }
        }
    }

    fun analyze(song: Song) {
        stopMetronome()
        _state.value = BpmUiState.Analyzing(song, progress = 0f)
        viewModelScope.launch {
            runCatching {
                analyzer.analyze(Uri.parse(song.sourceUri), song.durationMs) { progress ->
                    _state.value = BpmUiState.Analyzing(song, progress)
                }
            }.fold(
                onSuccess = { result ->
                    _state.value = if (result.windows.isEmpty()) {
                        BpmUiState.Failed(song, "No beat could be detected in this song.")
                    } else {
                        BpmUiState.Ready(song, result, metronomeOn = false, activeWindowIndex = 0)
                    }
                },
                onFailure = { error ->
                    _state.value = BpmUiState.Failed(song, error.userMessage ?: "Analysis failed")
                },
            )
        }
    }

    fun reset() {
        stopMetronome()
        _state.value = BpmUiState.Picker
    }

    fun toggleMetronome() {
        val ready = _state.value as? BpmUiState.Ready ?: return
        if (ready.metronomeOn) {
            stopMetronome()
            _state.value = ready.copy(metronomeOn = false)
            return
        }
        // Play the analyzed song and tick along with the active window's tempo.
        playerController.setQueue(listOf(ready.song.toSpec()), startIndex = 0)
        playerController.play()
        _state.value = ready.copy(metronomeOn = true)
        metronomeJob = viewModelScope.launch {
            while (isActive) {
                val (basePos, baseAt, playing) = anchor
                if (!playing) {
                    delay(150)
                    continue
                }
                val now = basePos + (SystemClock.elapsedRealtime() - baseAt)
                val result = (_state.value as? BpmUiState.Ready)?.result ?: break
                val window = result.windows.lastOrNull { now >= it.startMs } ?: result.windows.first()
                val periodMs = (60_000f / window.bpm).toLong().coerceIn(200L, 2_000L)
                val nextBeat = window.beatPhaseMs +
                    ceil((now - window.beatPhaseMs).toDouble() / periodMs).toLong() * periodMs
                delay((nextBeat - now).coerceAtLeast(1L))
                // Re-check after sleeping: a seek or pause makes this beat stale.
                val (pos2, at2, playing2) = anchor
                val recomputed = pos2 + (SystemClock.elapsedRealtime() - at2)
                if (playing2 && abs(recomputed - nextBeat) <= BEAT_TOLERANCE_MS) {
                    metronome.tick()
                }
            }
        }
    }

    private fun stopMetronome() {
        metronomeJob?.cancel()
        metronomeJob = null
    }

    override fun onCleared() {
        stopMetronome()
        metronome.release()
        super.onCleared()
    }

    private fun Song.toSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        source = source,
    )

    private companion object {
        const val BEAT_TOLERANCE_MS = 60L
    }
}
