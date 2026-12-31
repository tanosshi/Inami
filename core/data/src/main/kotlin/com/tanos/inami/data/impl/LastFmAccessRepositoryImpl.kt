package com.tanos.inami.data.impl

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.AdaptiveRepository
import com.tanos.inami.data.LastFmAccessRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.internal.LastFmCatalogSource
import com.tanos.inami.model.LastFmAccessState
import com.tanos.inami.model.LastFmKeyCheck
import com.tanos.inami.model.LastFmKeyPlacement
import com.tanos.inami.model.LastFmKeyProblem
import com.tanos.inami.model.LastFmKeySlot
import com.tanos.inami.network.lastfm.LastFmCredentials
import com.tanos.inami.network.lastfm.LastFmGuard
import com.tanos.inami.network.lastfm.LastFmGuardState
import com.tanos.inami.network.lastfm.LastFmKeyRouter
import com.tanos.inami.network.lastfm.LastFmKeyValidator
import com.tanos.inami.network.lastfm.MutableLastFmConfigProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
internal class LastFmAccessRepositoryImpl @Inject constructor(
    private val config: MutableLastFmConfigProvider,
    private val guard: LastFmGuard,
    private val router: LastFmKeyRouter,
    private val validator: LastFmKeyValidator,
    private val adaptive: AdaptiveRepository,
    private val lastFm: LastFmRepository,
    private val catalog: LastFmCatalogSource,
    @param:ApplicationScope private val scope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val io: CoroutineDispatcher,
) : LastFmAccessRepository {

    private val keyMutex = Mutex()

    private val guardState = flow { emitAll(guard.state) }.flowOn(io)

    private val adaptiveOn = adaptive.state.map { it.enabled }.distinctUntilChanged()

    override val changes: Flow<LastFmAccessState> = combine(guardState, config.revision, adaptiveOn) { guarded, _, adapting ->
        toAccess(guarded, adapting)
    }.distinctUntilChanged().flowOn(io)

    override val state: StateFlow<LastFmAccessState> = changes
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LastFmAccessState())

    override suspend fun useOwnKey(apiKey: String, sharedSecret: String, placement: LastFmKeyPlacement): LastFmKeyCheck = keyMutex.withLock {
        val credentials = LastFmCredentials(apiKey.trim(), sharedSecret.trim())
        if (credentials.apiKey.isEmpty()) return@withLock LastFmKeyCheck.InvalidKey
        val main = withContext(io) { config.credentials(LastFmKeySlot.MAIN) }
        if (!credentials.canSign && placement == LastFmKeyPlacement.REPLACE && main != null) {
            return@withLock LastFmKeyCheck.Failed("The main key signs you in, so it needs its shared secret")
        }
        // The main key signs in. One without its secret can't, so it is kept as the added one even when it is alone.
        val adds = !credentials.canSign || (placement == LastFmKeyPlacement.ADD && main != null)
        val slot = if (adds) LastFmKeySlot.ADDED else LastFmKeySlot.MAIN
        if (slot == LastFmKeySlot.ADDED && main?.apiKey.equals(credentials.apiKey, ignoreCase = true)) {
            return@withLock LastFmKeyCheck.Failed("Inami already uses this key. Add a different one.")
        }
        val check = validator.check(credentials)
        if (check !is LastFmKeyCheck.Saved) return@withLock check
        // Saving and signing out must finish together once started, or the session outlives its key.
        withContext(NonCancellable) { commit(slot, credentials, check) }
    }

    private suspend fun commit(slot: LastFmKeySlot, credentials: LastFmCredentials, check: LastFmKeyCheck.Saved): LastFmKeyCheck {
        val wasLimited = readsRefused()
        val changed = withContext(io) { config.credentials(slot) != credentials }
        val signsOut = changed && withContext(io) { config.signInSlot } == slot
        if (changed && !withContext(io) { config.save(slot, credentials) }) {
            return LastFmKeyCheck.Failed("This device couldn't store the key securely")
        }
        withContext(io) { guard.reset(slot) }
        if (signsOut) lastFm.signOut()
        learnFrom(slot, check)
        if (!signsOut) loadWhatOpenedUp(wasLimited)
        return check
    }

    override suspend fun useBuiltInKey() = keyMutex.withLock {
        if (withContext(io) { config.ownCredentials() } != null) removeKey(LastFmKeySlot.MAIN) { config.clearOwnKey() }
    }

    override suspend fun removeAddedKey() = keyMutex.withLock {
        if (withContext(io) { config.credentials(LastFmKeySlot.ADDED) } != null) removeKey(LastFmKeySlot.ADDED) { config.removeAddedKey() }
    }

    private suspend fun removeKey(slot: LastFmKeySlot, remove: () -> Boolean) = withContext(NonCancellable) {
        val signsOut = withContext(io) { config.signInSlot } == slot
        if (!withContext(io) { remove() }) return@withContext
        withContext(io) { guard.reset(slot) }
        if (signsOut) lastFm.signOut()
    }

    override suspend fun startAdapting() {
        val wasLimited = readsRefused()
        adaptive.setEnabled(true)
        loadWhatOpenedUp(wasLimited)
    }

    override suspend fun checkCurrentKey(): LastFmKeyCheck {
        val wasLimited = readsRefused()
        val signIn = withContext(io) { router.signInSlot() }
        val check = checkKey(signIn)
        LastFmKeySlot.entries.filter { it != signIn }.forEach { checkKey(it) }
        loadWhatOpenedUp(wasLimited)
        if (check == null) return LastFmKeyCheck.InvalidKey
        if (check !is LastFmKeyCheck.Saved || check.scrobblesOnly == false) return check
        // The other key may read what this one can't.
        return if (readsRefused()) check else LastFmKeyCheck.Saved(scrobblesOnly = check.scrobblesOnly?.let { false })
    }

    private suspend fun checkKey(slot: LastFmKeySlot): LastFmKeyCheck? {
        val credentials = withContext(io) { config.credentials(slot) } ?: return null
        return validator.check(credentials).also { check ->
            when (check) {
                is LastFmKeyCheck.Saved -> learnFrom(slot, check)
                LastFmKeyCheck.NeedsSecret -> withContext(io) { guard.recordReads(allowed = false, slot) }
                else -> Unit
            }
        }
    }

    private suspend fun learnFrom(slot: LastFmKeySlot, check: LastFmKeyCheck.Saved) = withContext(io) {
        guard.recordSuccess(signedByInami = true, slot)
        check.scrobblesOnly?.let { guard.recordReads(allowed = !it, slot) }
    }

    private suspend fun readsRefused(): Boolean = withContext(io) { router.readsRefused() }

    /** Someone who just got Last.fm Pro sees their stats right away instead of after the next recheck. */
    private suspend fun loadWhatOpenedUp(wasLimited: Boolean) {
        if (!wasLimited || readsRefused()) return
        catalog.clear()
        scope.launch {
            lastFm.refreshProfile()
            lastFm.refreshHomeFeed(force = true)
        }
    }

    override suspend fun resume() {
        withContext(io) { guard.resume() }
    }

    private fun toAccess(guarded: LastFmGuardState, adapting: Boolean): LastFmAccessState {
        val breaker = guarded.breaker.settled(System.currentTimeMillis())
        val own = config.ownCredentials()
        val added = config.credentials(LastFmKeySlot.ADDED)
        val configured = added != null || config.credentials(LastFmKeySlot.MAIN) != null
        val signIn = router.signInSlot()
        val canSignIn = config.canSign(signIn)
        val read = router.readSlot()
        return LastFmAccessState(
            usingOwnKey = own != null,
            ownKeyHint = own?.apiKey?.takeLast(HINT_LENGTH),
            addedKeyHint = added?.apiKey?.takeLast(HINT_LENGTH),
            addedKeyProblem = if (added != null) guarded.added.problem else null,
            addedKeyReadsOnly = added != null && !added.canSign,
            signInKey = signIn,
            readKey = read,
            adapting = adapting,
            keyProblem = if (canSignIn) guarded.health(signIn).problem else LastFmKeyProblem.MISSING,
            scrobblesOnly = configured && guarded.health(read).scrobblesOnly,
            lovesRefused = canSignIn && guarded.health(signIn).scrobblesOnly,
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
