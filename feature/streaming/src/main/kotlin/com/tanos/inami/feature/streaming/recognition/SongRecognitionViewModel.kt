package com.tanos.inami.feature.streaming.recognition

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.AmbienceToggle
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SearchHistoryRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.recognition.HeardClip
import com.tanos.inami.data.recognition.RecognitionProblem
import com.tanos.inami.data.recognition.RecognitionStep
import com.tanos.inami.data.recognition.RecognizedSong
import com.tanos.inami.data.recognition.SongRecognizer
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Optional
import javax.inject.Inject
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface RecognitionUiState {
    data object Closed : RecognitionUiState

    data object AskConsent : RecognitionUiState

    /** Agreed; the screen makes sure the microphone is allowed and then calls [SongRecognitionViewModel.listen]. */
    data object NeedsMicrophone : RecognitionUiState

    data object MicrophoneDenied : RecognitionUiState

    data object Listening : RecognitionUiState

    data object Checking : RecognitionUiState

    data class Found(
        val song: RecognizedSong,
        val playable: Playable = Playable.Looking,
        /** Play was tapped and nothing is heard yet. */
        val starting: Boolean = false,
        val playError: String? = null,
    ) : RecognitionUiState

    data class Failed(val problem: RecognitionProblem) : RecognitionUiState
}

/** Where a recognized song can be played from. */
sealed interface Playable {
    data object Looking : Playable

    data class InLibrary(val song: Song) : Playable

    data class Online(val track: RemoteTrack) : Playable

    data object Nowhere : Playable
}

@HiltViewModel
class SongRecognitionViewModel @Inject constructor(
    recognizerSlot: Optional<SongRecognizer>,
    private val settingsRepository: SettingsRepository,
    private val musicRepository: MusicRepository,
    private val streamingRepository: StreamingRepository,
    private val searchHistoryRepository: SearchHistoryRepository,
    private val playerController: PlayerController,
    private val ambience: AmbienceToggle,
) : ViewModel() {
    private val recognizer = recognizerSlot.getOrNull()

    private val _state = MutableStateFlow<RecognitionUiState>(RecognitionUiState.Closed)
    val state: StateFlow<RecognitionUiState> = _state.asStateFlow()

    // Ten times a second, so apart from the state: only what draws them reads them.
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level.asStateFlow()
    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress.asStateFlow()

    private var job: Job? = null
    private var unsentClip: HeardClip? = null
    private var pausedMusic = false
    private var musicToRestore = false
    private var songBefore: Long? = null
    private var pausedAmbience = false

    fun open() {
        if (recognizer == null || _state.value != RecognitionUiState.Closed || job?.isActive == true) return
        job = viewModelScope.launch {
            val agreed = settingsRepository.observeSettings().first().songRecognitionConsent
            _state.value = if (agreed) RecognitionUiState.NeedsMicrophone else RecognitionUiState.AskConsent
        }
    }

    fun agree() {
        if (_state.value != RecognitionUiState.AskConsent) return
        _state.value = RecognitionUiState.NeedsMicrophone
        viewModelScope.launch { settingsRepository.setSongRecognitionConsent(true) }
    }

    fun onMicrophoneDenied() {
        if (_state.value == RecognitionUiState.NeedsMicrophone) _state.value = RecognitionUiState.MicrophoneDenied
    }

    fun askForMicrophone() {
        if (_state.value == RecognitionUiState.MicrophoneDenied) _state.value = RecognitionUiState.NeedsMicrophone
    }

    /** Only once the microphone is allowed. */
    fun listen() {
        val recognizer = recognizer ?: return
        if (_state.value == RecognitionUiState.Closed || _state.value == RecognitionUiState.AskConsent) return
        unsentClip = null
        silenceOwnSound()
        run {
            _level.value = 0f
            _progress.value = 0f
            _state.value = RecognitionUiState.Listening
            recognizer.listen().collect(::onStep)
        }
    }

    /** Sends what was heard again when that is what failed; the song may be over by now. Otherwise listens again. */
    fun retry() {
        val clip = unsentClip ?: return listen()
        val recognizer = recognizer ?: return
        run {
            _state.value = RecognitionUiState.Checking
            onStep(recognizer.identify(clip))
        }
    }

    /** Android mutes the microphone of an app that isn't on screen, so listening on would only hear silence. */
    fun onScreenLeft() {
        if (_state.value == RecognitionUiState.Listening) close()
    }

    fun close() {
        stop()
        resumeOwnSound()
    }

    /** Runs [begin], which starts the found song, and stays open until it is heard: an online song takes a moment. */
    fun play(begin: () -> Unit) {
        val found = _state.value as? RecognitionUiState.Found ?: return
        if (found.starting) return
        // From here on the old song must not come back, unless this one fails.
        musicToRestore = pausedMusic
        pausedMusic = false
        _state.value = found.copy(starting = true, playError = null)
        run {
            withTimeoutOrNull(START_LIMIT_MS) {
                val playback = playerController.structuralState
                if (playback.value.isPlaying) {
                    playerController.pause()
                    playback.first { !it.isPlaying }
                }
                val before = playback.value
                songBefore = before.currentSong?.id
                begin()
                // The app shows its own message for a player error, so there is nothing left to wait for.
                playback.first { it.isPlaying || it.playbackError != null && it.playbackError != before.playbackError }
            }
            close()
        }
    }

    /** Shows why the song didn't start; false when nobody is waiting for it here. */
    fun onPlayFailed(reason: String): Boolean {
        val found = _state.value as? RecognitionUiState.Found ?: return false
        // Once the player has the new song, only its extras can still fail.
        if (!found.starting || playerController.structuralState.value.currentSong?.id != songBefore) return false
        job?.cancel()
        pausedMusic = musicToRestore
        _state.value = found.copy(starting = false, playError = reason)
        return true
    }

    private fun stop() {
        job?.cancel()
        unsentClip = null
        _state.value = RecognitionUiState.Closed
    }

    override fun onCleared() = resumeOwnSound()

    private fun run(block: suspend () -> Unit) {
        job?.cancel()
        job = viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.value = RecognitionUiState.Failed(RecognitionProblem.SERVICE_FAILED)
            }
        }
    }

    private suspend fun onStep(step: RecognitionStep) {
        when (step) {
            is RecognitionStep.Listening -> {
                _level.value = step.level
                _progress.value = step.progress
            }
            RecognitionStep.Checking -> _state.value = RecognitionUiState.Checking
            is RecognitionStep.Failed -> {
                unsentClip = step.clip
                _state.value = RecognitionUiState.Failed(step.problem)
            }
            is RecognitionStep.Found -> {
                unsentClip = null
                _state.value = RecognitionUiState.Found(step.song)
                // Closing the sheet too early must not lose the name.
                searchHistoryRepository.record(step.song.searchText)
                _state.value = RecognitionUiState.Found(step.song, findPlayable(step.song))
            }
        }
    }

    private suspend fun findPlayable(song: RecognizedSong): Playable = try {
        inLibrary(song)?.let(Playable::InLibrary) ?: online(song)?.let(Playable::Online) ?: Playable.Nowhere
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Playable.Nowhere
    }

    private suspend fun inLibrary(song: RecognizedSong): Song? {
        val plainTitle = song.title.substringBefore(" (").substringBefore(" [").ifBlank { song.title }
        return TrackMatching.best(
            targetTitle = song.title,
            targetArtist = song.artist,
            targetDurationMs = 0L,
            candidates = musicRepository.search(plainTitle).first(),
            title = Song::title,
            artist = Song::artist,
            durationMs = Song::durationMs,
            minimum = SURE_MATCH,
        )
    }

    private suspend fun online(song: RecognizedSong): RemoteTrack? = withTimeoutOrNull(ONLINE_LOOKUP_MS) {
        TrackMatching.best(
            targetTitle = song.title,
            targetArtist = song.artist,
            targetDurationMs = 0L,
            candidates = streamingRepository.wantedSongs(song.searchText).getOrDefault(emptyList()),
            title = RemoteTrack::title,
            artist = RemoteTrack::artist,
            durationMs = RemoteTrack::durationMs,
            minimum = SURE_MATCH,
        )
    }

    /** Inami's own sound would be what the microphone hears. */
    private fun silenceOwnSound() {
        if (playerController.state.value.isPlaying) {
            pausedMusic = true
            playerController.pause()
        }
        if (ambience.isOn.value) {
            pausedAmbience = true
            ambience.toggle()
        }
    }

    private fun resumeOwnSound() {
        if (pausedMusic && !playerController.state.value.isPlaying) playerController.play()
        if (pausedAmbience && !ambience.isOn.value) ambience.toggle()
        pausedMusic = false
        pausedAmbience = false
    }

    private companion object {
        const val ONLINE_LOOKUP_MS = 10_000L

        /** Longer than finding a stream may take; after that the mini player shows how it goes. */
        const val START_LIMIT_MS = 80_000L

        /** Without a length to compare, the title has to match in full and the artist has to be right. */
        const val SURE_MATCH = 0.85f
    }
}

internal val RecognizedSong.searchText: String get() = "$artist $title".trim()
