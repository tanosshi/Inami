package com.tanos.inami.provider.soulseek.presence

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.SoulseekAccess
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.network.http.ConnectivityMonitor
import com.tanos.inami.network.http.NetworkAccessPolicy
import com.tanos.inami.provider.soulseek.data.internal.SoulseekCredentialStore
import com.tanos.inami.provider.soulseek.network.SoulseekClient
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekNetworkState
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekSessionException
import com.tanos.inami.provider.soulseek.share.SoulseekGate
import com.tanos.inami.provider.soulseek.share.SoulseekShareIndex
import com.tanos.inami.provider.soulseek.share.SoulseekShareSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekLoginException
import kotlinx.coroutines.flow.first

enum class PresencePhase { SIGNED_OUT, LOCKED, OFFLINE, CONNECTING, ONLINE, ELSEWHERE }

data class WishlistEntry(
    val query: String,
    val items: List<SoulseekSearchItem> = emptyList(),
    val newCount: Int = 0,
    val lastRunAt: Long = 0L,
)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
internal class SoulseekPresence @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: SoulseekClient,
    private val credentials: SoulseekCredentialStore,
    private val settings: SoulseekShareSettings,
    private val index: SoulseekShareIndex,
    private val gate: SoulseekGate,
    private val networkState: SoulseekNetworkState,
    private val connectivity: ConnectivityMonitor,
    settingsRepository: SettingsRepository,
    private val offlinePolicy: NetworkAccessPolicy,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val foreground = MutableStateFlow(false)
    private val phaseFlow = MutableStateFlow(PresencePhase.OFFLINE)
    private val elsewhere = MutableStateFlow(false)
    private val wishlistFlow = MutableStateFlow<Map<String, WishlistEntry>>(emptyMap())
    private var started = false
    private val enabled = settingsRepository.observeSettings()
        .map { it.soulseekSearchEnabled || it.soulseekStreamingEnabled }
        .distinctUntilChanged()

    val phase: StateFlow<PresencePhase> = phaseFlow.asStateFlow()
    val wishlist: StateFlow<Map<String, WishlistEntry>> = wishlistFlow.asStateFlow()

    fun start() {
        if (started) return
        started = true
        index.onChanged = { client.announceShares() }
        scope.launch {
            settings.config.map { it.sharingEnabled }.distinctUntilChanged().collect { client.announceShares() }
        }
        scope.launch { run() }
        scope.launch { syncService() }
    }

    fun setForeground(visible: Boolean) {
        foreground.value = visible
        if (visible) {
            index.refreshStarters()
        }
    }

    fun reclaim() {
        elsewhere.value = false
    }

    private suspend fun run() {
        combine(
            credentials.account.filterNotNull().map { it.username }.distinctUntilChanged(),
            gate.standing.map { it.access != SoulseekAccess.SHARING_OFF }.distinctUntilChanged(),
            combine(foreground, settings.config.map { it.stayOnlineInBackground }.distinctUntilChanged(), enabled) { visible, background, on ->
                on && (visible || background)
            },
            connectivity.isConnected,
            elsewhere,
        ) { account, sharing, wanted, connected, takenOver ->
            when {
                account == null -> PresencePhase.SIGNED_OUT
                takenOver -> PresencePhase.ELSEWHERE
                !sharing -> PresencePhase.LOCKED
                !wanted || !connected || offlinePolicy.isOffline -> PresencePhase.OFFLINE
                else -> PresencePhase.CONNECTING
            }
        }.distinctUntilChanged().collectLatest { target ->
            phaseFlow.value = target
            if (target == PresencePhase.CONNECTING) holdOnline()
        }
    }

    private suspend fun holdOnline() {
        var backoff = INITIAL_BACKOFF_MS
        while (true) {
            val saves = credentials.saves.value
            val login = credentials.get() ?: return
            phaseFlow.value = PresencePhase.CONNECTING
            var loginIsWrong = false
            try {
                coroutineScopeOnline(login.username, login.password)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: SoulseekSessionException) {
                if (!error.retryable) {
                    Log.i(TAG, "account taken over: ${error.message}")
                    elsewhere.value = true
                    return
                }
                Log.i(TAG, "presence dropped: ${error.message}")
                loginIsWrong = error.saysLoginIsWrong()
            } catch (error: Exception) {
                Log.i(TAG, "presence failed: ${error.message}")
                loginIsWrong = error.saysLoginIsWrong()
            }
            if (loginIsWrong) {
                // Asking again with the same login only looks like an attack to the server.
                phaseFlow.value = PresencePhase.OFFLINE
                credentials.saves.first { it != saves }
                backoff = INITIAL_BACKOFF_MS
                continue
            }
            if (phaseFlow.value == PresencePhase.ONLINE) backoff = INITIAL_BACKOFF_MS
            phaseFlow.value = PresencePhase.CONNECTING
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(MAX_BACKOFF_MS)
        }
    }

    private fun Throwable.saysLoginIsWrong(): Boolean =
        generateSequence(this) { it.cause }.any { it is SoulseekLoginException && it.loginIsWrong }

    private suspend fun coroutineScopeOnline(username: String, password: String) = kotlinx.coroutines.coroutineScope {
        var wishlistJob: kotlinx.coroutines.Job? = null
        try {
            client.stayOnline(username, password) {
                phaseFlow.value = PresencePhase.ONLINE
                wishlistJob = launch { runWishlist(username, password) }
            }
        } finally {
            wishlistJob?.cancel()
        }
    }

    fun addWish(query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.length < MIN_WISH) return false
        var added = false
        settings.update { config ->
            if (config.wishlist.size >= MAX_WISHES || config.wishlist.any { it.equals(trimmed, true) }) {
                config
            } else {
                added = true
                config.copy(wishlist = config.wishlist + trimmed)
            }
        }
        return added
    }

    fun removeWish(query: String) {
        settings.update { it.copy(wishlist = it.wishlist.filterNot { wish -> wish.equals(query, true) }) }
        wishlistFlow.update { it - query }
    }

    fun seenWish(query: String) {
        wishlistFlow.update { map -> map[query]?.let { map + (query to it.copy(newCount = 0)) } ?: map }
    }

    /** One saved search per server interval (12 min, 2 for privileged accounts), never faster. */
    private suspend fun runWishlist(username: String, password: String) {
        var index = 0
        while (true) {
            val wishes = settings.config.value.wishlist
            if (wishes.isNotEmpty()) {
                val query = wishes[index % wishes.size]
                index++
                runCatching {
                    var latest: List<SoulseekSearchItem> = emptyList()
                    withTimeoutOrNull(WISH_WINDOW) {
                        client.wishlistSearch(username, password, query).collect { latest = it.items }
                    }
                    mergeWish(query, latest)
                }
            }
            delay(networkState.wishlistIntervalSeconds.value.coerceAtLeast(MIN_WISH_INTERVAL_S) * 1000)
        }
    }

    private fun mergeWish(query: String, found: List<SoulseekSearchItem>) {
        wishlistFlow.update { map ->
            val previous = map[query] ?: WishlistEntry(query)
            val known = previous.items.mapTo(HashSet()) { "${it.username}\u0000${it.fileName}" }
            val fresh = found.filter { "${it.username}\u0000${it.fileName}" !in known }
            map + (query to previous.copy(
                items = (fresh + previous.items).take(MAX_WISH_ITEMS),
                newCount = previous.newCount + if (previous.lastRunAt == 0L) 0 else fresh.size,
                lastRunAt = System.currentTimeMillis(),
            ))
        }
    }

    private suspend fun syncService() {
        combine(phaseFlow, settings.config.map { it.stayOnlineInBackground }.distinctUntilChanged(), foreground) { phase, background, visible ->
            Triple(phase, background, visible)
        }.collect { (phase, background, visible) ->
            val keep = background && (phase == PresencePhase.ONLINE || phase == PresencePhase.CONNECTING)
            when {
                keep && visible && !SoulseekShareService.running -> runCatching {
                    ContextCompat.startForegroundService(context, Intent(context, SoulseekShareService::class.java))
                }
                !keep && SoulseekShareService.running -> context.stopService(Intent(context, SoulseekShareService::class.java))
            }
        }
    }

    private companion object {
        const val TAG = "SoulseekPresence"
        const val INITIAL_BACKOFF_MS = 5_000L
        const val MAX_BACKOFF_MS = 5 * 60_000L
        const val MIN_WISH = 3
        const val MAX_WISHES = 10
        const val MAX_WISH_ITEMS = 60
        const val MIN_WISH_INTERVAL_S = 120L
        val WISH_WINDOW = 15.seconds
    }
}
