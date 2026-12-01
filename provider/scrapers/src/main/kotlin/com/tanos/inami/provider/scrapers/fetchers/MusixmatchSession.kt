package com.tanos.inami.provider.scrapers.fetchers

import com.tanos.inami.data.metadata.optStr
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.tanos.inami.data.metadata.fetchers.MetadataHttp

/**
 * Shared Musixmatch desktop-API session: caches the keyless usertoken for the lyrics fetcher
 * and the lyrics translator. Tokens are captcha-gated occasionally — callers must treat a
 * null token as "provider unavailable" and move on.
 */
internal class MusixmatchSession {

    private val mutex = Mutex()

    @Volatile private var cachedToken: String? = null

    @Volatile private var tokenAtMs: Long = 0L

    fun headers(ua: String): Map<String, String> = mapOf(
        "User-Agent" to ua,
        "Cookie" to "AWSELB=0; AWSELBCORS=0",
    )

    suspend fun token(ua: String, http: MetadataHttp, forceRefresh: Boolean = false): String? {
        fun cached(): String? = cachedToken
            ?.takeIf { System.currentTimeMillis() - tokenAtMs < TOKEN_TTL_MS }
        if (!forceRefresh) cached()?.let { return it }
        mutex.withLock {
            if (!forceRefresh) cached()?.let { return it }
            val json = http.getJson(
                "https://apic-desktop.musixmatch.com/ws/1.1/token.get?app_id=web-desktop-app-v1.0&user_language=en",
                headers(ua),
                TOKEN_CALL_TIMEOUT_MS,
            ) ?: return null
            val message = json.optJSONObject("message")
            // Captcha-blocked tokens report a non-200 body status — fail gracefully.
            if (message?.optJSONObject("header")?.optInt("status_code", 0) != 200) return null
            val token = message.optJSONObject("body")?.optStr("user_token") ?: return null
            if (token.contains("UpgradeOnly")) return null
            cachedToken = token
            tokenAtMs = System.currentTimeMillis()
            return token
        }
    }

    fun invalidate() {
        cachedToken = null
    }

    private companion object {
        const val TOKEN_TTL_MS = 10 * 60_000L
        const val TOKEN_CALL_TIMEOUT_MS = 10_000L
    }
}
