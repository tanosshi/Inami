package com.tanos.inami.network.lastfm

import android.content.Context
import android.content.SharedPreferences
import com.tanos.inami.data.AdaptiveRepository
import com.tanos.inami.model.LastFmKeyProblem
import com.tanos.inami.model.LastFmKeySlot
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicLongArray
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.FormBody
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

data class LastFmKeyHealth(
    val problem: LastFmKeyProblem? = null,
    /** Last.fm refused to read anything for this key, because the account that owns it has no Last.fm Pro. */
    val scrobblesOnly: Boolean = false,
)

data class LastFmGuardState(
    val breaker: LastFmBreakerSnapshot = LastFmBreakerSnapshot(),
    val main: LastFmKeyHealth = LastFmKeyHealth(),
    val added: LastFmKeyHealth = LastFmKeyHealth(),
) {
    fun health(slot: LastFmKeySlot): LastFmKeyHealth = if (slot == LastFmKeySlot.MAIN) main else added

    fun withHealth(slot: LastFmKeySlot, change: (LastFmKeyHealth) -> LastFmKeyHealth): LastFmGuardState =
        if (slot == LastFmKeySlot.MAIN) copy(main = change(main)) else copy(added = change(added))
}

const val LASTFM_PRO_REQUIRED = 33

/**
 * Since 1 December 2026 a key only signs in and scrobbles unless its owner has Last.fm Pro: every other method, loving a
 * track included, answers error 33. https://support.last.fm/t/121188
 */
internal fun worksWithoutPro(method: String): Boolean = method.startsWith("auth.") || method in SCROBBLING_METHODS

private val SCROBBLING_METHODS = setOf("track.scrobble", "track.updateNowPlaying", "track.removeNowPlaying")

class LastFmPausedException(val untilMs: Long) : IOException("Last.fm is paused after repeated failures")

@Singleton
class LastFmGuard @Inject constructor(
    @ApplicationContext private val context: Context,
    private val adaptive: Provider<AdaptiveRepository>,
) {
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val lock = Any()
    private val _state = MutableStateFlow(LastFmGuardState())
    private val publicState = _state.asStateFlow()

    @Volatile
    private var loaded = false

    private val readsRefusedUntil = AtomicLongArray(LastFmKeySlot.entries.size)

    val state: StateFlow<LastFmGuardState>
        get() {
            ensureLoaded()
            return publicState
        }

    internal val adapting: Boolean
        get() = runCatching { adaptive.get().state.value.enabled }.getOrDefault(false)

    fun checkAllowed(userAction: Boolean) {
        if (userAction || !adapting) return
        ensureLoaded()
        val until = _state.value.breaker.pausedUntilMs
        if (until > System.currentTimeMillis()) throw LastFmPausedException(until)
    }

    /** The answer is the same for every read, so it is given locally until the next recheck instead of costing a round trip. */
    fun checkMethod(method: String, slot: LastFmKeySlot) {
        if (worksWithoutPro(method) || readsMayBeAsked(slot)) return
        throw LastFmApiException(LASTFM_PRO_REQUIRED, method, "Pro Required")
    }

    internal fun readsMayBeAsked(slot: LastFmKeySlot): Boolean {
        ensureLoaded()
        return readsRefusedUntil[slot.ordinal] <= System.currentTimeMillis()
    }

    /** Kept across restarts, so a start doesn't spend refused calls to learn it again. */
    fun recordReads(allowed: Boolean, slot: LastFmKeySlot) {
        ensureLoaded()
        val until = if (allowed) 0L else System.currentTimeMillis() + READS_RECHECK_MS
        if (allowed && readsRefusedUntil[slot.ordinal] == 0L && !_state.value.health(slot).scrobblesOnly) return
        readsRefusedUntil[slot.ordinal] = until
        prefs.edit().putLong(slot.pref(KEY_READS_REFUSED_UNTIL), until).apply()
        update { state -> state.withHealth(slot) { it.copy(scrobblesOnly = !allowed) } }
    }

    fun recordSuccess(signedByInami: Boolean, slot: LastFmKeySlot) {
        ensureLoaded()
        val problem = _state.value.health(slot).problem ?: return
        if (problem == LastFmKeyProblem.BAD_SECRET && !signedByInami) return
        update { state -> state.withHealth(slot) { it.copy(problem = null) } }
    }

    fun recordFailure(apiCode: Int?, httpCode: Int?, error: Throwable?, slot: LastFmKeySlot, hasSpare: Boolean) {
        ensureLoaded()
        val problem = when (apiCode) {
            10 -> LastFmKeyProblem.INVALID
            26 -> LastFmKeyProblem.SUSPENDED
            13 -> LastFmKeyProblem.BAD_SECRET
            else -> null
        }
        val strike = apiCode in STRIKE_API_CODES ||
            (httpCode != null && (httpCode >= 500 || httpCode == 429)) ||
            error is SocketTimeoutException
        if (problem == null && !strike) return
        val adapting = strike && adapting && !(problem != null && hasSpare)
        update { current ->
            current.withHealth(slot) { it.copy(problem = problem ?: it.problem) }.copy(
                breaker = if (adapting) current.breaker.withFailure(System.currentTimeMillis()) else current.breaker,
            )
        }
    }

    fun resume() = update { it.copy(breaker = it.breaker.resumed()) }

    /** For another key in [slot], which may have Pro. */
    fun reset(slot: LastFmKeySlot) {
        recordReads(allowed = true, slot)
        update { state -> state.withHealth(slot) { LastFmKeyHealth() }.copy(breaker = LastFmBreakerSnapshot()) }
    }

    fun settle() = update { it.copy(breaker = it.breaker.settled(System.currentTimeMillis())) }

    private fun update(transform: (LastFmGuardState) -> LastFmGuardState) {
        ensureLoaded()
        synchronized(lock) {
            val before = _state.value
            val after = transform(before)
            if (after == before) return
            _state.value = after
            persist(after)
        }
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            _state.value = read()
            val latest = System.currentTimeMillis() + READS_RECHECK_MS
            LastFmKeySlot.entries.forEach { slot ->
                readsRefusedUntil[slot.ordinal] = prefs.getLong(slot.pref(KEY_READS_REFUSED_UNTIL), 0L).coerceAtMost(latest)
            }
            loaded = true
        }
    }

    private fun read(): LastFmGuardState = runCatching {
        LastFmGuardState(
            breaker = LastFmBreakerSnapshot(
                failures = prefs.getString(KEY_FAILURES, null).orEmpty()
                    .split(',').mapNotNull { it.toLongOrNull() },
                step = prefs.getInt(KEY_STEP, 0),
                pausedUntilMs = prefs.getLong(KEY_PAUSED_UNTIL, 0L),
                longPause = prefs.getBoolean(KEY_LONG_PAUSE, false),
            ).settled(System.currentTimeMillis()),
            main = readHealth(LastFmKeySlot.MAIN),
            added = readHealth(LastFmKeySlot.ADDED),
        )
    }.getOrDefault(LastFmGuardState())

    private fun readHealth(slot: LastFmKeySlot) = LastFmKeyHealth(
        problem = prefs.getString(slot.pref(KEY_PROBLEM), null)
            ?.let { name -> LastFmKeyProblem.entries.firstOrNull { it.name == name } },
        scrobblesOnly = prefs.getBoolean(slot.pref(KEY_SCROBBLES_ONLY), false),
    )

    private fun LastFmKeySlot.pref(name: String): String = if (this == LastFmKeySlot.MAIN) name else "added_$name"

    private fun persist(state: LastFmGuardState) {
        prefs.edit()
            .putString(KEY_FAILURES, state.breaker.failures.joinToString(","))
            .putInt(KEY_STEP, state.breaker.step)
            .putLong(KEY_PAUSED_UNTIL, state.breaker.pausedUntilMs)
            .putBoolean(KEY_LONG_PAUSE, state.breaker.longPause)
            .apply {
                LastFmKeySlot.entries.forEach { slot ->
                    val health = state.health(slot)
                    putBoolean(slot.pref(KEY_SCROBBLES_ONLY), health.scrobblesOnly)
                    // Null removes it.
                    putString(slot.pref(KEY_PROBLEM), health.problem?.name)
                }
            }
            .apply()
    }

    private companion object {
        const val PREFS = "lastfm_guard"
        const val KEY_FAILURES = "failures"
        const val KEY_STEP = "step"
        const val KEY_PAUSED_UNTIL = "paused_until"
        const val KEY_LONG_PAUSE = "long_pause"
        const val KEY_PROBLEM = "key_problem"
        const val KEY_SCROBBLES_ONLY = "scrobbles_only"
        const val KEY_READS_REFUSED_UNTIL = "reads_refused_until"
        const val READS_RECHECK_MS = 6 * 60 * 60_000L

        val STRIKE_API_CODES = setOf(8, 10, 11, 13, 16, 26, 29)
    }
}

/** Requests that already carry a key keep it; one that isn't Inami's, a plugin's own, says nothing about Inami's keys. */
class LastFmGuardInterceptor(
    private val guard: LastFmGuard,
    private val keys: LastFmKeyRouter,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (!original.url.host.endsWith(API_HOST)) return chain.proceed(original)
        if (original.header(PROBE_HEADER) != null) {
            return chain.proceed(original.newBuilder().removeHeader(PROBE_HEADER).build())
        }

        val method = original.param("method").orEmpty()
        val ownKey = original.param("api_key")
        val signedByInami = ownKey == null
        val slot = if (ownKey == null) keys.slotFor(method) else keys.slotOf(ownKey) ?: return chain.proceed(original)
        guard.checkAllowed(userAction = method.startsWith("auth."))
        guard.checkMethod(method, slot)
        val request = original.newBuilder().tag(LastFmKeySlot::class.java, slot).build()

        val response = try {
            chain.proceed(request)
        } catch (error: LastFmApiException) {
            if (error.code == LASTFM_PRO_REQUIRED) guard.recordReads(allowed = false, slot)
            guard.recordFailure(apiCode = error.code, httpCode = null, error = error, slot, keys.hasSpare(slot, method))
            throw error
        } catch (error: IOException) {
            if (!chain.call().isCanceled()) {
                guard.recordFailure(apiCode = null, httpCode = null, error = error, slot, keys.hasSpare(slot, method))
            }
            throw error
        }

        val apiCode = runCatching { response.peekBody(ERROR_PEEK_BYTES).string() }.getOrNull()
            ?.let(LastFmDebugLog::parseApiError)?.code
        if (apiCode == LASTFM_PRO_REQUIRED) guard.recordReads(allowed = false, slot)
        if (apiCode == null && response.isSuccessful) {
            if (!worksWithoutPro(method)) guard.recordReads(allowed = true, slot)
            guard.recordSuccess(signedByInami, slot)
        } else {
            guard.recordFailure(apiCode = apiCode, httpCode = response.code, error = null, slot, keys.hasSpare(slot, method))
        }
        return response
    }

    private fun Request.param(name: String): String? =
        url.queryParameter(name) ?: (body as? FormBody)?.let { form ->
            (0 until form.size).firstOrNull { form.name(it) == name }?.let(form::value)
        }

    companion object {
        const val PROBE_HEADER = "X-Inami-LastFm-Probe"
        private const val API_HOST = "audioscrobbler.com"
        private const val ERROR_PEEK_BYTES = 256L
    }
}
