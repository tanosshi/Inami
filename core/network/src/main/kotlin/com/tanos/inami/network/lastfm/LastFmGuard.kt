package com.tanos.inami.network.lastfm

import android.content.Context
import android.content.SharedPreferences
import com.tanos.inami.data.AdaptiveRepository
import com.tanos.inami.model.LastFmKeyProblem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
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

data class LastFmGuardState(
    val breaker: LastFmBreakerSnapshot = LastFmBreakerSnapshot(),
    val keyProblem: LastFmKeyProblem? = null,
)

const val LASTFM_PRO_REQUIRED = 33

class LastFmPausedException(val untilMs: Long) : IOException("Last.fm is paused after repeated failures")

@Singleton
class LastFmGuard @Inject constructor(
    @ApplicationContext private val context: Context,
    private val adaptive: Provider<AdaptiveRepository>,
) {
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val lock = Any()
    private val _state = MutableStateFlow(LastFmGuardState())
    private val proOnlyUntil = ConcurrentHashMap<String, Long>()
    private val publicState = _state.asStateFlow()

    @Volatile
    private var loaded = false

    val state: StateFlow<LastFmGuardState>
        get() {
            ensureLoaded()
            return publicState
        }

    private val adapting: Boolean
        get() = runCatching { adaptive.get().state.value.enabled }.getOrDefault(false)

    fun checkAllowed(userAction: Boolean) {
        if (userAction || !adapting) return
        ensureLoaded()
        val until = _state.value.breaker.pausedUntilMs
        if (until > System.currentTimeMillis()) throw LastFmPausedException(until)
    }

    /**
     * Last.fm answers error 33 for methods it keeps for Pro keys (artist.getInfo, track.getSimilar): the same answer
     * on every call, so the method is answered locally until a later recheck instead of costing a round trip each time.
     */
    fun checkMethod(method: String) {
        ensureLoaded()
        val until = proOnlyUntil[method] ?: return
        if (until > System.currentTimeMillis()) throw LastFmApiException(LASTFM_PRO_REQUIRED, method, "Pro Required")
        if (proOnlyUntil.remove(method, until)) persistProOnly()
    }

    /** Kept across restarts, so each start doesn't spend one refused call per Pro method. */
    fun recordProOnly(method: String) {
        if (method.isBlank()) return
        ensureLoaded()
        proOnlyUntil[method] = System.currentTimeMillis() + PRO_ONLY_RECHECK_MS
        persistProOnly()
    }

    fun recordSuccess(signedByInami: Boolean) {
        ensureLoaded()
        val problem = _state.value.keyProblem ?: return
        if (problem == LastFmKeyProblem.BAD_SECRET && !signedByInami) return
        update { it.copy(keyProblem = null) }
    }

    fun recordFailure(apiCode: Int?, httpCode: Int?, error: Throwable?) {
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
        val adapting = strike && adapting
        update { current ->
            current.copy(
                keyProblem = problem ?: current.keyProblem,
                breaker = if (adapting) current.breaker.withFailure(System.currentTimeMillis()) else current.breaker,
            )
        }
    }

    fun resume() = update { it.copy(breaker = it.breaker.resumed()) }

    /** A new key may have Pro, so its refused methods are asked again. */
    fun reset() {
        update { LastFmGuardState() }
        proOnlyUntil.clear()
        persistProOnly()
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
            readProOnly()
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
            keyProblem = prefs.getString(KEY_PROBLEM, null)
                ?.let { name -> LastFmKeyProblem.entries.firstOrNull { it.name == name } },
        )
    }.getOrDefault(LastFmGuardState())

    private fun readProOnly() {
        val now = System.currentTimeMillis()
        prefs.getString(KEY_PRO_ONLY, null).orEmpty().split(',').forEach { entry ->
            val method = entry.substringBefore('=')
            val until = entry.substringAfter('=', "").toLongOrNull() ?: return@forEach
            if (method.isNotBlank() && until > now) proOnlyUntil[method] = until
        }
    }

    private fun persistProOnly() {
        prefs.edit().putString(KEY_PRO_ONLY, proOnlyUntil.entries.joinToString(",") { "${it.key}=${it.value}" }).apply()
    }

    private fun persist(state: LastFmGuardState) {
        prefs.edit()
            .putString(KEY_FAILURES, state.breaker.failures.joinToString(","))
            .putInt(KEY_STEP, state.breaker.step)
            .putLong(KEY_PAUSED_UNTIL, state.breaker.pausedUntilMs)
            .putBoolean(KEY_LONG_PAUSE, state.breaker.longPause)
            .apply { if (state.keyProblem == null) remove(KEY_PROBLEM) else putString(KEY_PROBLEM, state.keyProblem.name) }
            .apply()
    }

    private companion object {
        const val PREFS = "lastfm_guard"
        const val KEY_FAILURES = "failures"
        const val KEY_STEP = "step"
        const val KEY_PAUSED_UNTIL = "paused_until"
        const val KEY_LONG_PAUSE = "long_pause"
        const val KEY_PROBLEM = "key_problem"
        const val KEY_PRO_ONLY = "pro_only_until"
        const val PRO_ONLY_RECHECK_MS = 6 * 60 * 60_000L

        val STRIKE_API_CODES = setOf(8, 10, 11, 13, 16, 26, 29)
    }
}

class LastFmGuardInterceptor(private val guard: LastFmGuard) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (!original.url.host.endsWith(API_HOST)) return chain.proceed(original)
        if (original.header(PROBE_HEADER) != null) {
            return chain.proceed(original.newBuilder().removeHeader(PROBE_HEADER).build())
        }

        val method = original.param("method").orEmpty()
        guard.checkAllowed(userAction = method.startsWith("auth."))
        guard.checkMethod(method)
        val signedByInami = original.param("api_key") == null

        val response = try {
            chain.proceed(original)
        } catch (error: LastFmApiException) {
            if (error.code == LASTFM_PRO_REQUIRED) guard.recordProOnly(method)
            guard.recordFailure(apiCode = error.code, httpCode = null, error = error)
            throw error
        } catch (error: IOException) {
            if (!chain.call().isCanceled()) guard.recordFailure(apiCode = null, httpCode = null, error = error)
            throw error
        }

        val apiCode = runCatching { response.peekBody(ERROR_PEEK_BYTES).string() }.getOrNull()
            ?.let(LastFmDebugLog::parseApiError)?.code
        if (apiCode == LASTFM_PRO_REQUIRED) guard.recordProOnly(method)
        if (apiCode == null && response.isSuccessful) {
            guard.recordSuccess(signedByInami)
        } else {
            guard.recordFailure(apiCode = apiCode, httpCode = response.code, error = null)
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
