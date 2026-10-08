package com.tanos.inami.feature.library.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.LastFmHomeFeed
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LastFmHomeUiState(
    val connected: Boolean = false,
    val enabled: Boolean = true,
    val scrobbling: Boolean = false,
    val feed: LastFmHomeFeed = LastFmHomeFeed(),
    val resolvingKeys: Set<String> = emptySet(),
)

sealed interface LastFmHomeEvent {
    data class PlayLocal(val songId: Long) : LastFmHomeEvent
    data class Message(val text: String) : LastFmHomeEvent
}

@HiltViewModel
class LastFmHomeViewModel @Inject constructor(
    lastFmRepositoryProvider: Lazy<LastFmRepository>,
    private val musicRepository: MusicRepository,
    private val streamingRepository: StreamingRepository,
    private val playerController: PlayerController,
    settingsRepository: SettingsRepository,
    @Dispatcher(InamiDispatcher.Default) defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    // Resolved off Main: creating it initialises Tink, which a startup worker may already hold.
    private val lastFmRepository: Deferred<LastFmRepository> =
        viewModelScope.async(defaultDispatcher, start = CoroutineStart.LAZY) { lastFmRepositoryProvider.get() }

    private fun <T> fromLastFm(block: (LastFmRepository) -> Flow<T>): Flow<T> =
        flow { emitAll(block(lastFmRepository.await())) }

    private val resolving = MutableStateFlow<Set<String>>(emptySet())
    private val events = Channel<LastFmHomeEvent>(Channel.BUFFERED)
    val eventFlow: Flow<LastFmHomeEvent> = events.receiveAsFlow()

    val uiState: StateFlow<LastFmHomeUiState> = combine(
        fromLastFm { it.observeProfile() }.map { it.isLoggedIn }.distinctUntilChanged(),
        settingsRepository.observeSettings().map { (it.networking.lastFmTrackingEnabled && !it.networking.offlineMode) to it.scrobblingEnabled }
            .distinctUntilChanged(),
        fromLastFm { it.observeHomeFeed() },
        fromLastFm { it.observePendingScrobbleCount() },
        resolving,
    ) { connected, (enabled, scrobbling), feed, pending, keys ->
        LastFmHomeUiState(
            connected = connected,
            enabled = enabled,
            scrobbling = scrobbling,
            feed = feed.copy(pendingScrobbles = pending),
            resolvingKeys = keys,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LastFmHomeUiState())

    init {
        viewModelScope.launch {
            val repository = lastFmRepository.await()
            repository.observeProfile().map { it.isLoggedIn }.distinctUntilChanged().collect { connected ->
                if (connected) repository.refreshHomeFeed()
            }
        }
    }

    fun refresh() {
        viewModelScope.launch { lastFmRepository.await().refreshHomeFeed(force = true) }
    }

    fun retrySending() {
        viewModelScope.launch {
            when (lastFmRepository.await().flushPendingScrobbles()) {
                is InamiResult.Success -> events.send(LastFmHomeEvent.Message("Scrobbles sent to Last.fm"))
                else -> events.send(LastFmHomeEvent.Message("Last.fm is still unreachable; they'll send automatically"))
            }
        }
    }

    fun play(title: String, artist: String, durationMs: Long = 0L) {
        val key = "$artist|$title"
        if (key in resolving.value) return
        viewModelScope.launch {
            resolving.update { it + key }
            try {
                val local = findLocal(title, artist)
                if (local != null) {
                    events.send(LastFmHomeEvent.PlayLocal(local.id))
                    return@launch
                }
                val online = findOnline(title, artist, durationMs)
                if (online == null) {
                    events.send(LastFmHomeEvent.Message("Couldn't find \"$title\" to play"))
                    return@launch
                }
                when (val spec = streamingRepository.resolveToSpec(online)) {
                    is InamiResult.Success -> {
                        playerController.setQueue(listOf(spec.data.copy(title = title, artist = artist)), startIndex = 0)
                        playerController.play()
                    }
                    else -> events.send(LastFmHomeEvent.Message("Couldn't start \"$title\""))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                events.send(LastFmHomeEvent.Message("Couldn't play \"$title\""))
            } finally {
                resolving.update { it - key }
            }
        }
    }

    private suspend fun findLocal(title: String, artist: String): Song? {
        val hits = runCatching { musicRepository.search(title).first() }.getOrDefault(emptyList())
        return TrackMatching.best(
            targetTitle = title,
            targetArtist = artist,
            targetDurationMs = 0L,
            candidates = hits,
            title = { it.title },
            artist = { it.artist },
            durationMs = { it.durationMs },
            minimum = 0.7f,
        )
    }

    private suspend fun findOnline(title: String, artist: String, durationMs: Long): RemoteTrack? {
        for (query in listOf("$artist $title", "$artist $title official audio")) {
            val result = streamingRepository.search(query, limit = 10).first { it !is InamiResult.Loading }
            val hits = (result as? InamiResult.Success)?.data.orEmpty()
            TrackMatching.best(title, artist, durationMs, hits, { it.title }, { it.artist }, { it.durationMs })?.let { return it }
        }
        return null
    }
}
