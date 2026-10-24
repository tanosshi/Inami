package com.tanos.inami.network.potoken

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.network.newpipe.YouTubeDirectClient
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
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
)

@Singleton
class PoTokenMinter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val directClient: YouTubeDirectClient,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    @param:Dispatcher(InamiDispatcher.Main) private val mainDispatcher: CoroutineDispatcher,
) {
    private val mintLock = Mutex()

    @Volatile private var current: SessionPoToken? = null
    @Volatile private var failedUntilMillis = 0L

    suspend fun sessionToken(): SessionPoToken? {
        current?.takeIf(::isFresh)?.let { return it }
        return mintLock.withLock {
            current?.takeIf(::isFresh)?.let { return@withLock it }
            val waitMillis = failedUntilMillis - System.currentTimeMillis()
            if (waitMillis > 0) {
                Log.i(TAG, "Skipping PO token: the last attempt failed, next try in ${waitMillis / 1_000} s")
                return@withLock null
            }
            try {
                withTimeout(MINT_TIMEOUT_MS) { mint() }.also { current = it }
            } catch (timeout: TimeoutCancellationException) {
                onMintFailed("timed out after ${MINT_TIMEOUT_MS / 1_000} s", timeout)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                onMintFailed(error.message ?: error.javaClass.simpleName, error)
            }
        }
    }

    fun invalidate() {
        if (current != null) Log.i(TAG, "PO token dropped; the next yt-dlp run mints a new one")
        current = null
    }

    private suspend fun mint(): SessionPoToken {
        val startedAt = SystemClock.elapsedRealtime()
        Log.i(TAG, "Minting a PO token")
        val visitorData = directClient.currentVisitorData()
        val challenge = BotGuardProtocol.parseChallenge(post(BotGuardProtocol.CREATE_URL, BotGuardProtocol.createBody()))
        val interpreter = challenge.interpreterJavascript
            ?: fetchInterpreter(challenge.interpreterUrl ?: error("BotGuard challenge has no interpreter"))
        Log.i(
            TAG,
            "Challenge in ${SystemClock.elapsedRealtime() - startedAt} ms: VM ${challenge.globalName}, " +
                "interpreter ${interpreter.length / 1_024} KB, program ${challenge.program.length / 1_024} KB",
        )
        val page = withContext(mainDispatcher) { BotGuardWebView.open(context) }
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
            val lifetimeSeconds = (integrity.ttlSeconds - integrity.refreshThresholdSeconds).coerceAtLeast(MIN_LIFETIME_SECONDS)
            Log.i(
                TAG,
                "PO token ready in ${SystemClock.elapsedRealtime() - startedAt} ms: ${token.length} chars, " +
                    "valid ${lifetimeSeconds / 60} min, visitor ${visitorData.take(6)}…",
            )
            return SessionPoToken(visitorData, token, System.currentTimeMillis() + lifetimeSeconds * 1_000L)
        } finally {
            withContext(NonCancellable + mainDispatcher) { page.destroy() }
        }
    }

    private suspend fun post(url: String, body: String): String = runInterruptible(ioDispatcher) {
        val request = Request.Builder()
            .url(url)
            .apply { BotGuardProtocol.headers.forEach { (name, value) -> header(name, value) } }
            .post(body.toRequestBody(BotGuardProtocol.CONTENT_TYPE.toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("BotGuard ${url.substringAfterLast('/')}: HTTP ${response.code}")
            response.body?.string().orEmpty()
        }
    }

    private suspend fun fetchInterpreter(url: String): String = runInterruptible(ioDispatcher) {
        val absolute = if (url.startsWith("//")) "https:$url" else url
        val request = Request.Builder().url(absolute).header("User-Agent", BotGuardProtocol.USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("BotGuard interpreter: HTTP ${response.code}")
            response.body?.string().orEmpty()
        }
    }

    private fun onMintFailed(reason: String, error: Throwable): SessionPoToken? {
        failedUntilMillis = System.currentTimeMillis() + RETRY_AFTER_FAILURE_MS
        Log.w(TAG, "PO token failed: $reason. yt-dlp runs without one for ${RETRY_AFTER_FAILURE_MS / 60_000} min", error)
        return null
    }

    private fun isFresh(token: SessionPoToken): Boolean = System.currentTimeMillis() < token.expiresAtMillis

    companion object {
        const val TAG = "InamiPoToken"
        private const val MINT_TIMEOUT_MS = 20_000L
        private const val RETRY_AFTER_FAILURE_MS = 10 * 60_000L
        private const val MIN_LIFETIME_SECONDS = 10 * 60L
    }
}
