package com.tanos.inami.data.metadata.fetchers

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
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
    fun checkpoint(): Long = failureSequence.get()

    fun failuresSince(checkpoint: Long): List<MetadataHttpFailure> =
        failures.filter { it.sequence > checkpoint }

    fun cancelActiveRequests() {
        client.dispatcher.cancelAll()
    }

    fun getJson(url: String, headers: Map<String, String> = emptyMap(), callTimeoutMs: Long? = null): JSONObject? {
        val body = getText(url, headers, callTimeoutMs) ?: return null
        return runCatching { JSONObject(body) }.getOrNull()
    }

    fun getJsonArray(url: String, headers: Map<String, String> = emptyMap()): JSONArray? {
        val body = getText(url, headers) ?: return null
        return runCatching { JSONArray(body) }.getOrNull()
    }

    fun getText(url: String, headers: Map<String, String> = emptyMap(), callTimeoutMs: Long? = null): String? {
        val isLastFm = url.isLastFmUrl()
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return try {
            val call = client.newCall(builder.build())
            val timeout = callTimeoutMs ?: LAST_FM_CALL_TIMEOUT_MS.takeIf { isLastFm }
            timeout?.let { call.timeout().timeout(it, TimeUnit.MILLISECONDS) }
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val kind = if (response.code == 406 || response.code == 429 || response.code >= 500) {
                        MetadataHttpFailureKind.OVERLOADED
                    } else {
                        MetadataHttpFailureKind.HTTP
                    }
                    recordFailure(url, kind, "HTTP ${response.code}", response.code)
                    return null
                }
                response.body?.string()
            }
        } catch (error: IOException) {
            recordFailure(url, MetadataHttpFailureKind.NETWORK, error.message)
            null
        } catch (error: RuntimeException) {
            recordFailure(url, MetadataHttpFailureKind.OTHER, error.message)
            null
        }
    }

    fun postJson(url: String, body: String, headers: Map<String, String> = emptyMap()): String? {
        val builder = Request.Builder()
            .url(url)
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
        headers.forEach { (k, v) -> builder.header(k, v) }
        return try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    val kind = if (response.code == 406 || response.code == 429 || response.code >= 500) {
                        MetadataHttpFailureKind.OVERLOADED
                    } else {
                        MetadataHttpFailureKind.HTTP
                    }
                    recordFailure(url, kind, "HTTP ${response.code}", response.code)
                    return null
                }
                response.body?.string()
            }
        } catch (error: IOException) {
            recordFailure(url, MetadataHttpFailureKind.NETWORK, error.message)
            null
        } catch (error: RuntimeException) {
            recordFailure(url, MetadataHttpFailureKind.OTHER, error.message)
            null
        }
    }

    fun finalUrl(url: String, headers: Map<String, String> = emptyMap()): String? {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 429 || response.code in 500..599) {
                        recordFailure(url, MetadataHttpFailureKind.OVERLOADED, "HTTP ${response.code}")
                    }
                    return null
                }
                response.request.url.toString()
            }
        } catch (error: IOException) {
            recordFailure(url, MetadataHttpFailureKind.NETWORK, error.message)
            null
        } catch (error: RuntimeException) {
            recordFailure(url, MetadataHttpFailureKind.OTHER, error.message)
            null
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
    }
}

enum class MetadataHttpFailureKind { NETWORK, OVERLOADED, HTTP, OTHER }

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
