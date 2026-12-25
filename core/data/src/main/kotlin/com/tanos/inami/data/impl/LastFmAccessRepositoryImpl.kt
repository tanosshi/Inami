package com.tanos.inami.data.impl

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.AdaptiveRepository
import com.tanos.inami.data.LastFmAccessRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.model.LastFmAccessState
import com.tanos.inami.model.LastFmKeyCheck
import com.tanos.inami.model.LastFmKeyProblem
import com.tanos.inami.network.lastfm.LastFmCredentials
import com.tanos.inami.network.lastfm.LastFmGuard
import com.tanos.inami.network.lastfm.LastFmGuardState
import com.tanos.inami.network.lastfm.LastFmKeyValidator
import com.tanos.inami.network.lastfm.MutableLastFmConfigProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
internal class LastFmAccessRepositoryImpl @Inject constructor(
    private val config: MutableLastFmConfigProvider,
    private val guard: LastFmGuard,
    private val validator: LastFmKeyValidator,
    private val adaptive: AdaptiveRepository,
    private val lastFm: LastFmRepository,
    @ApplicationScope scope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val io: CoroutineDispatcher,
) : LastFmAccessRepository {

    private data class KeyInfo(val own: Boolean, val hint: String?, val configured: Boolean)

    private val keyInfo = MutableStateFlow<KeyInfo?>(null)
    private val keyMutex = Mutex()

    private val guardState = flow { emitAll(guard.state) }.flowOn(io)

    private val adaptiveOn = adaptive.state.map { it.enabled }.distinctUntilChanged()

    override val changes: Flow<LastFmAccessState> = combine(guardState, keyInfo, adaptiveOn) { guarded, key, adapting ->
        toAccess(guarded, key ?: readKeyInfo(), adapting)
    }.flowOn(io)

    override val state: StateFlow<LastFmAccessState> = changes
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LastFmAccessState())

    override suspend fun useOwnKey(apiKey: String, sharedSecret: String): LastFmKeyCheck = keyMutex.withLock {
        val credentials = LastFmCredentials(apiKey.trim(), sharedSecret.trim())
        if (credentials.apiKey.isEmpty() || credentials.sharedSecret.isEmpty()) {
            return@withLock LastFmKeyCheck.Failed("Both the API key and the shared secret are needed")
        }
        val check = validator.check(credentials)
        if (check != LastFmKeyCheck.Saved) return@withLock check
        // Saving and signing out must finish together once started, or the session outlives its key.
        withContext(NonCancellable) { commitOwnKey(credentials) }
    }

    private suspend fun commitOwnKey(credentials: LastFmCredentials): LastFmKeyCheck {
        val saved = withContext(io) {
            val previous = config.current()
            when {
                previous.apiKey == credentials.apiKey && previous.sharedSecret == credentials.sharedSecret -> SaveOutcome.UNCHANGED
                config.saveOwnKey(credentials) -> SaveOutcome.CHANGED
                else -> SaveOutcome.FAILED
            }
        }
        return when (saved) {
            SaveOutcome.FAILED -> LastFmKeyCheck.Failed("This device couldn't store the key securely")
            SaveOutcome.UNCHANGED -> {
                withContext(io) { guard.reset() }
                LastFmKeyCheck.Saved
            }
            SaveOutcome.CHANGED -> {
                switchedKey()
                LastFmKeyCheck.Saved
            }
        }
    }

    private enum class SaveOutcome { UNCHANGED, CHANGED, FAILED }

    override suspend fun useBuiltInKey() {
        keyMutex.withLock {
            if (withContext(io) { config.ownCredentials() } == null) return
            withContext(NonCancellable + io) { config.clearOwnKey() }
            withContext(NonCancellable) { switchedKey() }
        }
    }

    override suspend fun checkCurrentKey(): LastFmKeyCheck {
        val current = withContext(io) { config.current() }
        if (!current.isConfigured) return LastFmKeyCheck.InvalidKey
        return validator.check(LastFmCredentials(current.apiKey, current.sharedSecret))
    }

    override suspend fun resume() {
        withContext(io) { guard.resume() }
    }

    private suspend fun switchedKey() {
        withContext(io) {
            guard.reset()
            keyInfo.value = readKeyInfo()
        }
        lastFm.signOut()
    }

    private fun readKeyInfo(): KeyInfo {
        val own = config.ownCredentials()
        return KeyInfo(
            own = own != null,
            hint = own?.apiKey?.takeLast(HINT_LENGTH),
            configured = config.current().isConfigured,
        ).also { keyInfo.compareAndSet(null, it) }
    }

    private fun toAccess(guarded: LastFmGuardState, key: KeyInfo, adapting: Boolean): LastFmAccessState {
        val breaker = guarded.breaker.settled(System.currentTimeMillis())
        return LastFmAccessState(
            usingOwnKey = key.own,
            ownKeyHint = key.hint,
            keyProblem = if (!key.configured) LastFmKeyProblem.MISSING else guarded.keyProblem,
            pausedUntilMs = if (adapting) breaker.pausedUntilMs else 0L,
            longPause = adapting && breaker.longPause,
            recentFailures = if (adapting) breaker.failures.size else 0,
            failureLimit = breaker.failureLimit,
        )
    }

    private companion object {
        const val HINT_LENGTH = 4
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
