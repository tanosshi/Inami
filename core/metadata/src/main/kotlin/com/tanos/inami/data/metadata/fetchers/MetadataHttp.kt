package com.tanos.inami.data.metadata.fetchers

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONArray
import org.json.JSONObject
import com.tanos.inami.data.metadata.optStr
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeoutException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

private val RANDOM_USER_AGENTS = listOf(
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Safari/605.1.15",
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.0.0 Safari/537.36",
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:125.0) Gecko/20100101 Firefox/125.0",
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Mobile/15E148 Safari/604.1",
)

fun randomBrowserUserAgent(): String = RANDOM_USER_AGENTS.random()

class MetadataHttp(private val client: OkHttpClient) {

    private val failureSequence = AtomicLong(0)
    private val failures = ConcurrentLinkedQueue<MetadataHttpFailure>()
    private val activeCalls = ConcurrentHashMap.newKeySet<Call>()
    private val inFlight = ConcurrentHashMap<String, CompletableFuture<String?>>()
    private val customProviderHttp = CustomProviderHttp(client)

    fun checkpoint(): Long = failureSequence.get()

    fun failuresSince(checkpoint: Long): List<MetadataHttpFailure> =
        failures.filter { it.sequence > checkpoint }

    fun cancelActiveRequests() {
        activeCalls.toList().forEach(Call::cancel)
        customProviderHttp.cancelActiveRequests()
    }

    internal fun activeRequestCount(): Int = activeCalls.size

    fun getJson(
        url: String,
        headers: Map<String, String> = emptyMap(),
        callTimeoutMs: Long? = null,
    ): JSONObject? {
        val body = getText(url, headers, callTimeoutMs) ?: return null
        return runCatching { JSONObject(body) }.getOrNull()
    }

    fun getJsonArray(url: String, headers: Map<String, String> = emptyMap()): JSONArray? {
        val body = getText(url, headers) ?: return null
        return runCatching { JSONArray(body) }.getOrNull()
    }

    /**
     * Identical GETs running at the same time share one call: lyrics racers, cover lookups and artist pages often
     * ask the same catalog URL at once. The user agent is left out of the match since it is picked at random.
     */
    fun getText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        callTimeoutMs: Long? = null,
    ): String? {
        val timeout = callTimeoutMs ?: LAST_FM_CALL_TIMEOUT_MS.takeIf { url.isLastFmUrl() }
            ?: DEFAULT_CALL_TIMEOUT_MS
        val key = sharedKey(url, headers)
        val mine = CompletableFuture<String?>()
        inFlight.putIfAbsent(key, mine)?.let { shared -> return awaitShared(shared, timeout) }
        var body: String? = null
        try {
            val builder = Request.Builder().url(url)
            headers.forEach { (name, value) -> builder.header(name, value) }
            body = execute(url, builder.build(), timeout) { response -> response.body?.string() }
            return body
        } finally {
            inFlight.remove(key, mine)
            mine.complete(body)
        }
    }

    private fun awaitShared(shared: CompletableFuture<String?>, timeoutMs: Long): String? = try {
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
        read: (Response) -> T?,
    ): T? {
        val call = client.newCall(request)
        activeCalls += call
        return try {
            call.timeout().timeout(callTimeoutMs, TimeUnit.MILLISECONDS)
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val kind = if (response.code == 406 || response.code == 429 || response.code >= 500) {
                        MetadataHttpFailureKind.OVERLOADED
                    } else {
                        MetadataHttpFailureKind.HTTP
                    }
                    recordFailure(url, kind, "HTTP ${response.code}", response.code)
                    null
                } else {
                    read(response)
                }
            }
        } catch (error: IOException) {
            val cancelled = call.isCanceled()
            recordFailure(
                url = url,
                kind = if (cancelled) MetadataHttpFailureKind.CANCELLED else MetadataHttpFailureKind.NETWORK,
                message = if (cancelled) "cancelled" else error.javaClass.simpleName,
            )
            null
        } catch (error: RuntimeException) {
            recordFailure(url, MetadataHttpFailureKind.OTHER, error.javaClass.simpleName)
            null
        } finally {
            activeCalls -= call
        }
    }

    private fun recordFailure(
        url: String,
        kind: MetadataHttpFailureKind,
        message: String?,
        statusCode: Int? = null,
    ) {
        failures += MetadataHttpFailure(
            sequence = failureSequence.incrementAndGet(),
            url = url,
            kind = kind,
            message = message,
            statusCode = statusCode,
        )
        while (failures.size > MAX_RECORDED_FAILURES) failures.poll()
    }

    private companion object {
        const val MAX_RECORDED_FAILURES = 200
        const val LAST_FM_CALL_TIMEOUT_MS = 7_000L
        const val DEFAULT_CALL_TIMEOUT_MS = 20_000L
    }
}

enum class MetadataHttpFailureKind { NETWORK, OVERLOADED, HTTP, CANCELLED, OTHER }

data class MetadataHttpFailure(
    val sequence: Long,
    val url: String,
    val kind: MetadataHttpFailureKind,
    val message: String?,
    val statusCode: Int? = null,
)

private fun String.isLastFmUrl(): Boolean =
    contains("last.fm", ignoreCase = true) || contains("audioscrobbler.com", ignoreCase = true)

fun JSONObject.optStr(name: String): String? =
    optString(name, "").trim().takeIf { it.isNotBlank() }
