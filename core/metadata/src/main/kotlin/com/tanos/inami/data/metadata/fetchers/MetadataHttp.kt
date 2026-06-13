package com.tanos.inami.data.metadata.fetchers

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

private val RANDOM_USER_AGENTS = listOf(
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Safari/605.1.15",
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.0.0 Safari/537.36",
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:125.0) Gecko/20100101 Firefox/125.0",
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Mobile/15E148 Safari/604.1",
)

fun randomBrowserUserAgent(): String = RANDOM_USER_AGENTS.random()

class MetadataHttp(private val client: OkHttpClient) {

    fun getJson(url: String, headers: Map<String, String> = emptyMap()): JSONObject? {
        val body = getText(url, headers) ?: return null
        return runCatching { JSONObject(body) }.getOrNull()
    }

    fun getJsonArray(url: String, headers: Map<String, String> = emptyMap()): JSONArray? {
        val body = getText(url, headers) ?: return null
        return runCatching { JSONArray(body) }.getOrNull()
    }

    fun getText(url: String, headers: Map<String, String> = emptyMap()): String? {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return runCatching {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        }.getOrNull()
    }

    fun finalUrl(url: String, headers: Map<String, String> = emptyMap()): String? {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return runCatching {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) return null
                response.request.url.toString()
            }
        }.getOrNull()
    }
}

fun JSONObject.optStr(name: String): String? =
    optString(name, "").trim().takeIf { it.isNotBlank() }
