package com.tanos.inami.data.metadata.fetchers

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONObject
import com.tanos.inami.data.metadata.optStr
import com.tanos.inami.network.http.HostRateLimitInterceptor
import com.tanos.inami.network.http.HostRateLimiter
import com.tanos.inami.network.http.RateLimitPermit
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeoutException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class MetadataHttp(private val client: OkHttpClient) {

    private val failureSequence = AtomicLong(0)
    private val failures = ConcurrentLinkedQueue<MetadataHttpFailure>()
    private val activeCalls = ConcurrentHashMap.newKeySet<Call>()
    private val inFlight = ConcurrentHashMap<String, CompletableFuture<SharedBody>>()
    private val itunesSearches = ConcurrentHashMap<String, CachedSearch>()
    private val customProviderHttp = CustomProviderHttp(client)
    private val cancelEpoch = AtomicLong(0)

    // Taken from the client so every MetadataHttp shares the app-wide buckets without new constructor plumbing.
    private val rateLimiter: HostRateLimiter? =
        client.interceptors.firstNotNullOfOrNull { (it as? HostRateLimitInterceptor)?.limiter }

    fun checkpoint(): Long = failureSequence.get()

    /** Inside [abortOnCancel] only its own failures count, so songs looked up side by side don't blame each other. */
    fun failuresSince(checkpoint: Long): List<MetadataHttpFailure> {
        val owner = CURRENT_GROUP.get()?.root
        return failures.filter { it.sequence > checkpoint && (owner == null || it.owner === owner) }
    }

    fun cancelActiveRequests() {
        cancelEpoch.incrementAndGet()
        activeCalls.toList().forEach(Call::cancel)
        customProviderHttp.cancelActiveRequests()
    }

    internal fun activeRequestCount(): Int = activeCalls.size

    /**
     * Runs [block] so that its requests are aborted the moment its coroutine is cancelled. Calls block their thread,
     * so without this a lookup that lost a race keeps its connection open until the call timeout ends it.
     */
    suspend fun <T> abortOnCancel(block: suspend () -> T): T = coroutineScope {
        val group = CallGroup(CURRENT_GROUP.get())
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                group.abort()
            }
        }
        try {
            withContext(CURRENT_GROUP.asContextElement(group)) { block() }
        } finally {
            group.finished = true
            watcher.cancel()
        }
    }

    internal fun markInconclusive() {
        CURRENT_GROUP.get()?.markInconclusive()
    }

    suspend fun <T> withOutcome(block: suspend () -> T): RequestOutcome<T> {
        val group = CallGroup(CURRENT_GROUP.get())
        val value = withContext(CURRENT_GROUP.asContextElement(group)) { block() }
        group.finished = true
        return RequestOutcome(value, conclusive = !group.inconclusive)
    }

    fun getJson(
        url: String,
        headers: Map<String, String> = emptyMap(),
        callTimeoutMs: Long? = null,
    ): JSONObject? {
        val body = getText(url, headers, callTimeoutMs) ?: return null
        return runCatching { JSONObject(body) }.getOrNull()
    }

    /**
     * Identical GETs running at the same time share one call: lyrics racers, cover lookups and artist pages often
     * ask the same catalog URL at once. The user agent is left out of the match since it does not change the answer.
     */
    fun getText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        callTimeoutMs: Long? = null,
    ): String? {
        val timeout = callTimeoutMs ?: LAST_FM_CALL_TIMEOUT_MS.takeIf { url.isLastFmUrl() }
            ?: DEFAULT_CALL_TIMEOUT_MS
        val search = ItunesSearch.of(url)
        search?.let(::cachedItunes)?.let { return it }
        val key = sharedKey(url, headers)
        while (true) {
            val mine = CompletableFuture<SharedBody>()
            val shared = inFlight.putIfAbsent(key, mine)
            if (shared != null) {
                val result = awaitShared(shared, timeout) ?: run {
                    markInconclusive()
                    return null
                }
                // The caller that made the call gave up on it; this one still wants the answer.
                if (result.abandoned) continue
                result.failure?.let { failure ->
                    CURRENT_GROUP.get()?.markInconclusive()
                    if (CURRENT_GROUP.get()?.root !== failure.owner) {
                        recordFailure(url, failure.kind, failure.message, failure.statusCode)
                    }
                }
                return result.body
            }
            var body: String? = null
            var failure: MetadataHttpFailure? = null
            try {
                val builder = Request.Builder().url(url)
                headers.forEach { (name, value) -> builder.header(name, value) }
                body = execute(url, builder.build(), timeout, onInconclusive = { failure = it }) { response ->
                    response.body?.string()
                }
                if (search != null && body != null) rememberItunes(search, body)
                return body
            } finally {
                inFlight.remove(key, mine)
                val abandoned = body == null && CURRENT_GROUP.get()?.aborted == true
                mine.complete(SharedBody(body, abandoned, failure))
            }
        }
    }

    /**
     * iTunes allows about 15 searches a minute and one enrich asks the same song search up to three times (track
     * match, cover, word-synced lyrics) with different limits. A larger answer serves a smaller ask for a while.
     */
    private fun cachedItunes(search: ItunesSearch): String? {
        val hit = itunesSearches[search.key] ?: return null
        if (System.currentTimeMillis() - hit.savedAtMs > ITUNES_CACHE_MS || hit.limit < search.limit) return null
        return hit.body
    }

    private fun rememberItunes(search: ItunesSearch, body: String) {
        if (itunesSearches.size >= ITUNES_CACHE_SIZE) {
            val cutoff = System.currentTimeMillis() - ITUNES_CACHE_MS
            itunesSearches.entries.removeIf { it.value.savedAtMs < cutoff }
            if (itunesSearches.size >= ITUNES_CACHE_SIZE) itunesSearches.clear()
        }
        itunesSearches.merge(search.key, CachedSearch(search.limit, body, System.currentTimeMillis())) { old, new ->
            if (old.limit > new.limit && System.currentTimeMillis() - old.savedAtMs <= ITUNES_CACHE_MS) old else new
        }
    }

    private class ItunesSearch(val key: String, val limit: Int) {
        companion object {
            fun of(url: String): ItunesSearch? {
                val parsed = url.toHttpUrlOrNull() ?: return null
                if (parsed.host != "itunes.apple.com" || parsed.encodedPath != "/search") return null
                val key = parsed.queryParameterNames.filter { it != "limit" }.sorted()
                    .joinToString("&") { "$it=${parsed.queryParameter(it).orEmpty().trim().lowercase()}" }
                return ItunesSearch(key, parsed.queryParameter("limit")?.toIntOrNull() ?: DEFAULT_ITUNES_LIMIT)
            }
        }
    }

    private class CachedSearch(val limit: Int, val body: String, val savedAtMs: Long)

    private fun awaitShared(shared: CompletableFuture<SharedBody>, timeoutMs: Long): SharedBody? = try {
        shared.get(timeoutMs, TimeUnit.MILLISECONDS)
    } catch (_: TimeoutException) {
        null
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        null
    } catch (_: ExecutionException) {
        null
    }

    private fun sharedKey(url: String, headers: Map<String, String>): String =
        headers.entries
            .filterNot { it.key.equals("User-Agent", ignoreCase = true) }
            .sortedBy { it.key.lowercase() }
            .joinToString(separator = "\n", prefix = "$url\n") { "${it.key.lowercase()}:${it.value}" }

    internal fun getCustomProviderText(
        url: String,
        headers: Map<String, String>,
    ): CustomProviderHttpResponse? = customProviderHttp.get(url, headers)

    internal fun postCustomProviderJson(
        url: String,
        body: String,
        headers: Map<String, String>,
    ): CustomProviderHttpResponse? = customProviderHttp.postJson(url, body, headers)

    fun postJson(
        url: String,
        body: String,
        headers: Map<String, String> = emptyMap(),
        callTimeoutMs: Long = DEFAULT_CALL_TIMEOUT_MS,
    ): String? {
        val builder = Request.Builder()
            .url(url)
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
        headers.forEach { (key, value) -> builder.header(key, value) }
        return execute(url, builder.build(), callTimeoutMs) { response -> response.body?.string() }
    }

    fun finalUrl(
        url: String,
        headers: Map<String, String> = emptyMap(),
        callTimeoutMs: Long = DEFAULT_CALL_TIMEOUT_MS,
    ): String? {
        val builder = Request.Builder().url(url)
        headers.forEach { (key, value) -> builder.header(key, value) }
        return execute(url, builder.build(), callTimeoutMs) { response -> response.request.url.toString() }
    }

    private fun <T> execute(
        url: String,
        request: Request,
        callTimeoutMs: Long,
        onInconclusive: (MetadataHttpFailure) -> Unit = {},
        read: (Response) -> T?,
    ): T? {
        val group = CURRENT_GROUP.get()
        val call = client.newCall(awaitPermit(url, request, group, onInconclusive) ?: return null)
        fun inconclusive(kind: MetadataHttpFailureKind, message: String?, statusCode: Int? = null) {
            group?.markInconclusive()
            onInconclusive(recordFailure(url, kind, message, statusCode))
        }
        activeCalls += call
        group?.join(call)
        return try {
            call.timeout().timeout(callTimeoutMs, TimeUnit.MILLISECONDS)
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val message = "HTTP ${response.code}"
                    if (response.code == 406 || response.code == 429 || response.code >= 500) {
                        inconclusive(MetadataHttpFailureKind.OVERLOADED, message, response.code)
                    } else {
                        recordFailure(url, MetadataHttpFailureKind.HTTP, message, response.code)
                    }
                    null
                } else {
                    read(response)
                }
            }
        } catch (error: IOException) {
            val cancelled = call.isCanceled()
            inconclusive(
                kind = if (cancelled) MetadataHttpFailureKind.CANCELLED else MetadataHttpFailureKind.NETWORK,
                message = if (cancelled) "cancelled" else error.javaClass.simpleName,
            )
            null
        } catch (error: RuntimeException) {
            inconclusive(MetadataHttpFailureKind.OTHER, error.javaClass.simpleName)
            null
        } finally {
            group?.leave(call)
            activeCalls -= call
        }
    }

    /**
     * Waits for the host's rate-limit permit before the call starts, so queueing behind a batch enrich doesn't eat into
     * the call timeout. Null when the wait was abandoned; the request is then inconclusive, never a miss.
     */
    private fun awaitPermit(
        url: String,
        request: Request,
        group: CallGroup?,
        onInconclusive: (MetadataHttpFailure) -> Unit,
    ): Request? {
        val limiter = rateLimiter ?: return request
        val epoch = cancelEpoch.get()
        val granted = limiter.acquire(request.url.host) { group?.aborted == true || cancelEpoch.get() != epoch }
        if (granted) return request.newBuilder().tag(RateLimitPermit::class.java, RateLimitPermit).build()
        val cancelled = group?.aborted == true || cancelEpoch.get() != epoch
        group?.markInconclusive()
        onInconclusive(
            recordFailure(
                url = url,
                kind = if (cancelled) MetadataHttpFailureKind.CANCELLED else MetadataHttpFailureKind.OVERLOADED,
                message = if (cancelled) "cancelled" else "local rate limit",
            ),
        )
        return null
    }

    private fun recordFailure(
        url: String,
        kind: MetadataHttpFailureKind,
        message: String?,
        statusCode: Int? = null,
    ): MetadataHttpFailure {
        val failure = MetadataHttpFailure(
            sequence = failureSequence.incrementAndGet(),
            url = url,
            kind = kind,
            message = message,
            statusCode = statusCode,
            owner = CURRENT_GROUP.get()?.root,
        )
        failures += failure
        while (failures.size > MAX_RECORDED_FAILURES) failures.poll()
        return failure
    }

    private companion object {
        const val MAX_RECORDED_FAILURES = 200
        const val LAST_FM_CALL_TIMEOUT_MS = 7_000L
        const val DEFAULT_CALL_TIMEOUT_MS = 20_000L
        const val ITUNES_CACHE_MS = 10 * 60_000L
        const val ITUNES_CACHE_SIZE = 256
        const val DEFAULT_ITUNES_LIMIT = 50
    }
}

data class RequestOutcome<T>(val value: T, val conclusive: Boolean)

/** [failure] is set when the source never really answered. */
internal class SharedBody(val body: String?, val abandoned: Boolean, val failure: MetadataHttpFailure?)

class CallGroup internal constructor(private val parent: CallGroup?) {
    internal val root: CallGroup = parent?.root ?: this

    private val calls = ConcurrentHashMap.newKeySet<Call>()

    @Volatile
    var inconclusive = false
        private set

    fun markInconclusive() {
        inconclusive = true
        parent?.markInconclusive()
    }

    @Volatile
    var finished = false

    @Volatile
    private var abortedHere = false

    val aborted: Boolean get() = abortedHere || parent?.aborted == true

    fun join(call: Call) {
        calls += call
        parent?.join(call)
        if (aborted) call.cancel()
    }

    fun leave(call: Call) {
        calls -= call
        parent?.leave(call)
    }

    fun abort() {
        if (finished) return
        abortedHere = true
        calls.forEach(Call::cancel)
    }
}

internal val CURRENT_GROUP = ThreadLocal<CallGroup?>()

enum class MetadataHttpFailureKind { NETWORK, OVERLOADED, HTTP, CANCELLED, OTHER }

data class MetadataHttpFailure(
    val sequence: Long,
    val url: String,
    val kind: MetadataHttpFailureKind,
    val message: String?,
    val statusCode: Int? = null,
    val owner: CallGroup? = null,
)

private fun String.isLastFmUrl(): Boolean =
    contains("last.fm", ignoreCase = true) || contains("audioscrobbler.com", ignoreCase = true)

fun JSONObject.optStr(name: String): String? =
    optString(name, "").trim().takeIf { it.isNotBlank() }
