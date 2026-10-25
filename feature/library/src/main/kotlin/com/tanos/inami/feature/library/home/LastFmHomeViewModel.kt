package com.tanos.inami.feature.library.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.LIST_ARTWORK_PREFETCH_PX
import com.tanos.inami.feature.library.lastfm.LastFmLaunchResult
import com.tanos.inami.feature.library.lastfm.notInLibraryMessage
import com.tanos.inami.feature.library.lastfm.LastFmLibraryBridge
import com.tanos.inami.model.LastFmHomeFeed
import com.tanos.inami.model.LastFmSurface
import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LastFmHomeUiState(
    val connected: Boolean = false,
    val username: String = "",
    val enabled: Boolean = true,
    val scrobbling: Boolean = false,
    val feed: LastFmHomeFeed = LastFmHomeFeed(),
    val resolvingKeys: Set<String> = emptySet(),
    val localCovers: Map<String, String> = emptyMap(),
)

sealed interface LastFmHomeEvent {
    data class PlayLocal(val songId: Long) : LastFmHomeEvent
    data class Message(val text: String) : LastFmHomeEvent
}

@HiltViewModel
class LastFmHomeViewModel @Inject constructor(
    lastFmRepositoryProvider: Lazy<LastFmRepository>,
    private val bridge: LastFmLibraryBridge,
    private val settingsRepository: SettingsRepository,
    @Dispatcher(InamiDispatcher.Default) defaultDispatcher: CoroutineDispatcher,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val prefetchedArtwork = HashSet<String>()

    // Resolved off Main: creating it initialises Tink, which a startup worker may already hold.
    private val lastFmRepository: Deferred<LastFmRepository> =
        viewModelScope.async(defaultDispatcher, start = CoroutineStart.LAZY) { lastFmRepositoryProvider.get() }

    private fun <T> fromLastFm(block: (LastFmRepository) -> Flow<T>): Flow<T> =
        flow { emitAll(block(lastFmRepository.await())) }

    private val resolving = MutableStateFlow<Set<String>>(emptySet())
    private val events = Channel<LastFmHomeEvent>(Channel.BUFFERED)
    val eventFlow: Flow<LastFmHomeEvent> = events.receiveAsFlow()

    private val feed = fromLastFm { it.observeHomeFeed() }

    private val localCovers: Flow<Map<String, String>> = feed
        .map { current -> current.coverCandidates() }
        .distinctUntilChanged()
        .mapLatest { candidates -> bridge.localCovers(candidates) }
        .onStart { emit(emptyMap()) }
        .flowOn(defaultDispatcher)

    val uiState: StateFlow<LastFmHomeUiState> = combine(
        combine(
            fromLastFm { it.observeProfile() }.map { it.isLoggedIn to it.username }.distinctUntilChanged(),
            settingsRepository.observeSettings().map { settings ->
                Triple(
                    settings.networking.lastFmTrackingEnabled && !settings.networking.offlineMode,
                    settings.scrobblingEnabled,
                    settings.lastFm.shows(LastFmSurface.HOME_FEED),
                )
            }.distinctUntilChanged(),
            ::Pair,
        ),
        feed,
        fromLastFm { it.observePendingScrobbleCount() },
        resolving,
        localCovers,
    ) { (account, flags), feed, pending, keys, covers ->
        val (connected, username) = account
        val (tracking, scrobbling, showOnHome) = flags
        LastFmHomeUiState(
            connected = connected,
            username = username,
            enabled = tracking && showOnHome,
            scrobbling = scrobbling,
            feed = feed.copy(pendingScrobbles = pending),
            resolvingKeys = keys,
            localCovers = covers,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LastFmHomeUiState())

    init {
        // Rows only load covers for composed items; warming the first screen of each row makes them appear at once.
        viewModelScope.launch(defaultDispatcher) {
            feed.map { it.firstScreenArtwork() }.distinctUntilChanged().collect { urls ->
                val loader = SingletonImageLoader.get(context)
                urls.filter(prefetchedArtwork::add).forEach { url ->
                    loader.enqueue(ImageRequest.Builder(context).data(url).size(LIST_ARTWORK_PREFETCH_PX).build())
                }
            }
        }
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

    /** Turns scrobbling on and sends whatever was played while it was off and is still waiting. */
    fun enableScrobbling() {
        viewModelScope.launch {
            settingsRepository.setScrobblingEnabled(true)
            runCatching { lastFmRepository.await().flushPendingScrobbles() }
            events.send(LastFmHomeEvent.Message("Scrobbling is on"))
        }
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
                when (val result = bridge.launch(title, artist, durationMs)) {
                    is LastFmLaunchResult.Local -> events.send(LastFmHomeEvent.PlayLocal(result.songId))
                    LastFmLaunchResult.Streaming -> Unit
                    LastFmLaunchResult.NotInLibrary -> events.send(LastFmHomeEvent.Message(notInLibraryMessage(title)))
                    LastFmLaunchResult.NotFound -> events.send(LastFmHomeEvent.Message("Couldn't find \"$title\" to play"))
                    LastFmLaunchResult.Failed -> events.send(LastFmHomeEvent.Message("Couldn't start \"$title\""))
                }
            } finally {
                resolving.update { it - key }
            }
        }
    }
}

private fun LastFmHomeFeed.firstScreenArtwork(): List<String> = listOf(
    listOfNotNull(nowPlaying?.artworkUrl),
    recentTracks.mapNotNull { it.artworkUrl },
    weeklyTracks.mapNotNull { it.artworkUrl },
    discover.mapNotNull { it.artworkUrl },
    lovedTracks.mapNotNull { it.artworkUrl },
    weeklyArtists.mapNotNull { it.artworkUrl },
).flatMap { row -> row.filter(String::isNotBlank).take(FIRST_SCREEN_ARTWORK) }

private const val FIRST_SCREEN_ARTWORK = 5

private fun LastFmHomeFeed.coverCandidates(): List<Pair<String, String>> = buildList {
    nowPlaying?.let { add(it.artist to it.name) }
    recentTracks.forEach { add(it.artist to it.name) }
    weeklyTracks.forEach { add(it.artist to it.name) }
    discover.forEach { add(it.artist to it.title) }
    lovedTracks.forEach { add(it.artist to it.name) }
}.distinct()
