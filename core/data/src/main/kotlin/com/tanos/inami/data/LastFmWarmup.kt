package com.tanos.inami.data

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.history.LastFmHistoryCatchUp
import com.tanos.inami.model.LastFmPeriod
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface LastFmWarmupState {
    data object Idle : LastFmWarmupState

    data class Running(val step: String, val completed: Int, val total: Int) : LastFmWarmupState

    data class Done(val steps: Int) : LastFmWarmupState

    data class Failed(val message: String) : LastFmWarmupState
}

@Singleton
class LastFmWarmup @Inject constructor(
    private val lastFmRepository: Provider<LastFmRepository>,
    private val historyCatchUp: Provider<LastFmHistoryCatchUp>,
    private val settingsRepository: SettingsRepository,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val _state = MutableStateFlow<LastFmWarmupState>(LastFmWarmupState.Idle)

    val state: StateFlow<LastFmWarmupState> = _state.asStateFlow()

    fun attach(scope: CoroutineScope) {
        scope.launch(ioDispatcher) {
            val repository = lastFmRepository.get()
            combine(
                repository.observeProfile().map { it.isLoggedIn to it.username }.distinctUntilChanged(),
                settingsRepository.observeSettings()
                    .map { it.networking.lastFmTrackingEnabled && !it.networking.offlineMode }
                    .distinctUntilChanged(),
            ) { (loggedIn, username), enabled -> username.takeIf { loggedIn && enabled && it.isNotBlank() } }
                .distinctUntilChanged()
                .collectLatest { username ->
                    if (username == null) {
                        _state.value = LastFmWarmupState.Idle
                    } else {
                        coroutineScope {
                            launch { catchUpHistory(username) }
                            warm(this, repository)
                        }
                    }
                }
        }
    }

    private suspend fun catchUpHistory(username: String) {
        try {
            historyCatchUp.get().run(username)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }

    private suspend fun warm(scope: CoroutineScope, repository: LastFmRepository) {
        val steps: List<Pair<String, suspend () -> Unit>> = listOf(
            "Home feed" to { repository.refreshHomeFeed(force = false) },
            "Your taste" to { repository.tasteProfile(force = false) },
            "Recently played" to {
                repository.coveredRecent(repository.recentScrobbles(RECENT_LIMIT).take(COVER_LIMIT)).collect()
            },
            "Most played" to {
                repository.coveredTracks(repository.topTracks(LastFmPeriod.OVERALL, TOP_LIMIT).take(COVER_LIMIT)).collect()
            },
            "Loved tracks" to {
                repository.coveredTracks(repository.lovedTracks(LOVED_LIMIT).take(COVER_LIMIT)).collect()
            },
        )
        val visible = AtomicBoolean(false)
        val progress = AtomicReference(LastFmWarmupState.Running(steps.first().first, 0, steps.size))
        val reveal = scope.launch {
            delay(VISIBLE_AFTER_MS)
            visible.set(true)
            _state.value = progress.get()
        }
        try {
            steps.forEachIndexed { index, (label, step) ->
                progress.set(LastFmWarmupState.Running(label, index, steps.size))
                if (visible.get()) _state.value = progress.get()
                runCatching { step() }.onFailure { if (it is CancellationException) throw it }
            }
            reveal.cancel()
            _state.update { if (visible.get()) LastFmWarmupState.Done(steps.size) else LastFmWarmupState.Idle }
        } catch (cancelled: CancellationException) {
            reveal.cancel()
            _state.value = LastFmWarmupState.Idle
            throw cancelled
        } catch (error: Exception) {
            reveal.cancel()
            _state.value = if (visible.get()) LastFmWarmupState.Failed(error.message ?: "Last.fm couldn't be reached") else LastFmWarmupState.Idle
        }
    }

    private companion object {
        const val VISIBLE_AFTER_MS = 1_200L
        const val RECENT_LIMIT = 200
        const val TOP_LIMIT = 200
        const val LOVED_LIMIT = 200
        const val COVER_LIMIT = 40
    }
}
