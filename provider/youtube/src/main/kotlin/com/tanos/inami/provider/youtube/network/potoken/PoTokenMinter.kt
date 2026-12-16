package com.tanos.inami.provider.youtube.network.potoken

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.network.http.HttpOriginTag
import com.tanos.inami.provider.youtube.network.newpipe.YouTubeVisitorStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class SessionPoToken(
    val visitorData: String,
    val token: String,
    val expiresAtMillis: Long,
    val userAgent: String,
)

/**
 * Mints and caches the PO token every anonymous client shares. Minting and invalidation take the same [mintLock], and
 * every mint carries a generation number: an invalidation raised while a mint is running marks that generation dirty,
 * so its result is dropped and the mint restarts instead of the WebView being destroyed under a live resolve.
 */
@Singleton
class PoTokenMinter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val visitors: YouTubeVisitorStore,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    @param:Dispatcher(InamiDispatcher.Main) private val mainDispatcher: CoroutineDispatcher,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val mintLock = Mutex()
    private val generation = AtomicLong(0)

    @Volatile private var current: SessionPoToken? = null
    @Volatile private var failedUntilMillis = 0L

    /** True while a mint holds [mintLock]; invalidation then leaves page cleanup to that mint. */
    @Volatile private var minting = false

    /** Set by [invalidate] so a mint that finishes after it discards its result and runs again. */
    @Volatile private var restartRequested = false

    /** Open only for one mint; a live WebView keeps a large native allocation. Main thread only. */
    private var page: BotGuardWebView? = null

    /** The token already in hand, without opening a WebView to mint one. */
    fun cachedToken(): SessionPoToken? = current?.takeIf(::isFresh)

    suspend fun sessionToken(): SessionPoToken? {
        current?.takeIf(::isFresh)?.let { return it }
        return mintLock.withLock {
            current?.takeIf(::isFresh)?.let { return@withLock it }
            val waitMillis = failedUntilMillis - System.currentTimeMillis()
            if (waitMillis > 0) {
                Log.i(TAG, "Skipping PO token: the last attempt failed, next try in ${waitMillis / 1_000} s")
                return@withLock null
            }
            repeat(MAX_MINT_ATTEMPTS) { attempt ->
                restartRequested = false
                val mintGeneration = generation.incrementAndGet()
                minting = true
                val token = try {
                    withTimeout(MINT_TIMEOUT_MS) { mint(mintGeneration) }
                } catch (timeout: TimeoutCancellationException) {
                    onMintFailed("timed out after ${MINT_TIMEOUT_MS / 1_000} s", timeout)
                    null
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    onMintFailed(error.message ?: error.javaClass.simpleName, error)
                    null
                } finally {
                    minting = false
                }
                val stillWanted = !restartRequested && generation.get() == mintGeneration
                if (token != null && stillWanted) {
                    current = token
                    return@withLock token
                }
                if (token != null) {
                    Log.i(TAG, "Discarding PO token from generation $mintGeneration: invalidated mid-mint")
                }
                if (attempt < MAX_MINT_ATTEMPTS - 1) Log.i(TAG, "Restarting the PO token mint")
            }
            null
        }
    }

    /**
     * Drops [failedToken] after YouTube refused it. A newer token, or a newer mint, is left alone. The cached page is
     * destroyed only when no mint is running; otherwise the running mint drops its own result and closes it.
     */
    fun invalidate(failedToken: String? = null) {
        val cached = current
        if (failedToken != null && cached != null && cached.token != failedToken) return
        current = null
        restartRequested = true
        generation.incrementAndGet()
        if (cached != null) Log.i(TAG, "PO token dropped")
        if (minting) return
        scope.launch(mainDispatcher) {
            mintLock.withLock { closePage() }
            Log.i(TAG, "BotGuard page closed")
        }
    }

    private suspend fun mint(mintGeneration: Long): SessionPoToken {
        val startedAt = SystemClock.elapsedRealtime()
        Log.i(TAG, "Minting a PO token")
        val visitorData = visitors.current()
        val challenge = BotGuardProtocol.parseChallenge(post(BotGuardProtocol.CREATE_URL, BotGuardProtocol.createBody()))
            ?: throw IOException("BotGuard challenge could not be parsed")
        val interpreter = challenge.interpreterJavascript
            ?: fetchInterpreter(challenge.interpreterUrl ?: throw IOException("BotGuard challenge has no interpreter"))
        Log.i(
            TAG,
            "Challenge in ${SystemClock.elapsedRealtime() - startedAt} ms: VM ${challenge.globalName}, " +
                "interpreter ${interpreter.length / 1_024} KB, program ${challenge.program.length / 1_024} KB",
        )
        val page = page()
        try {
            val botGuardResponse = withContext(mainDispatcher) {
                page.evaluate(interpreter)
                page.snapshot(challenge)
            }
            Log.i(TAG, "BotGuard snapshot after ${SystemClock.elapsedRealtime() - startedAt} ms")
            val integrity = BotGuardProtocol.parseIntegrityToken(
                post(BotGuardProtocol.GENERATE_IT_URL, BotGuardProtocol.generateItBody(botGuardResponse)),
            )
            val token = withContext(mainDispatcher) {
                page.unlockMinter(integrity.token)
                page.mint(visitorData)
            }
            if (token.isBlank()) throw IOException("BotGuard minted an empty token")
            if (generation.get() != mintGeneration) {
                Log.i(TAG, "PO token minted after invalidation; its result will be discarded")
            }
            val lifetimeSeconds =
                (integrity.ttlSeconds - integrity.refreshThresholdSeconds).coerceAtLeast(MIN_LIFETIME_SECONDS)
            Log.i(
                TAG,
                "PO token ready in ${SystemClock.elapsedRealtime() - startedAt} ms: ${token.length} chars, " +
                    "valid ${lifetimeSeconds / 60} min, visitor ${visitorData.take(6)}…",
            )
            return SessionPoToken(
                visitorData = visitorData,
                token = token,
                expiresAtMillis = System.currentTimeMillis() + lifetimeSeconds * 1_000L,
                userAgent = BotGuardProtocol.USER_AGENT,
            )
        } catch (error: Exception) {
            // A page that failed mid-mint is not trusted for the next attempt.
            Log.w(TAG, "Mint failed on the BotGuard page: ${error.message}", error)
            throw error
        } finally {
            closePage()
        }
    }

    private suspend fun page(): BotGuardWebView {
        page?.let { return it }
        val opened = try {
            withContext(mainDispatcher) { BotGuardWebView.open(context) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Log.w(TAG, "WebView init failed: ${error.message}", error)
            throw IOException("WebView init failed: ${error.message}", error)
        }
        page = opened
        return opened
    }

    private suspend fun closePage() {
        val open = page ?: return
        page = null
        withContext(NonCancellable + mainDispatcher) { open.destroy() }
    }

    private suspend fun post(url: String, body: String): String = runInterruptible(ioDispatcher) {
        val request = Request.Builder()
            .url(url)
            .apply { BotGuardProtocol.headers.forEach { (name, value) -> header(name, value) } }
            .tag(HttpOriginTag::class.java, HttpOriginTag("PoTokenMinter.post", "provider.youtube"))
            .post(body.toRequestBody(BotGuardProtocol.CONTENT_TYPE.toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("BotGuard ${url.substringAfterLast('/')}: HTTP ${response.code}")
            response.body?.string().orEmpty()
        }
    }

    private suspend fun fetchInterpreter(url: String): String = runInterruptible(ioDispatcher) {
        val absolute = if (url.startsWith("//")) "https:$url" else url
        val request = Request.Builder().url(absolute)
            .header("User-Agent", BotGuardProtocol.USER_AGENT)
            .tag(HttpOriginTag::class.java, HttpOriginTag("PoTokenMinter.fetchInterpreter", "provider.youtube"))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("BotGuard interpreter: HTTP ${response.code}")
            response.body?.string().orEmpty()
        }
    }

    private fun onMintFailed(reason: String, error: Throwable): SessionPoToken? {
        failedUntilMillis = System.currentTimeMillis() + RETRY_AFTER_FAILURE_MS
        Log.w(TAG, "PO token failed: $reason. Resolves run without one for ${RETRY_AFTER_FAILURE_MS / 60_000} min", error)
        return null
    }

    private fun isFresh(token: SessionPoToken): Boolean =
        token.token.isNotBlank() && System.currentTimeMillis() < token.expiresAtMillis

    companion object {
        const val TAG = "InamiPoToken"
        private const val MINT_TIMEOUT_MS = 20_000L
        private const val RETRY_AFTER_FAILURE_MS = 2 * 60_000L
        private const val MIN_LIFETIME_SECONDS = 10 * 60L
        private const val MAX_MINT_ATTEMPTS = 2
    }
}
