package com.tanos.inami.data

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.concurrent.atomic.AtomicBoolean

internal object DesktopNewPipe {
    private val initialized = AtomicBoolean(false)
    @Volatile private var cookieProvider: (() -> String?)? = null
    @Volatile private var setCookieConsumer: ((requestCookies: String, setCookieHeaders: List<String>) -> Unit)? = null

    fun ensureInitialized(
        client: OkHttpClient,
        cookieProvider: (() -> String?)? = null,
        setCookieConsumer: ((requestCookies: String, setCookieHeaders: List<String>) -> Unit)? = null,
    ) {
        this.cookieProvider = cookieProvider
        this.setCookieConsumer = setCookieConsumer
        if (initialized.compareAndSet(false, true)) {
            NewPipe.init(
                DesktopNewPipeDownloader(client, { this.cookieProvider?.invoke() }, { rc, sc -> this.setCookieConsumer?.invoke(rc, sc) }),
                Localization.DEFAULT,
                ContentCountry("US"),
            )
        }
    }
}

private class DesktopNewPipeDownloader(
    private val client: OkHttpClient,
    private val cookieProvider: () -> String?,
    private val setCookieConsumer: (requestCookies: String, setCookieHeaders: List<String>) -> Unit,
) : Downloader() {
    override fun execute(request: Request): Response {
        val data = request.dataToSend()
        val url = request.url()
        val builder = okhttp3.Request.Builder()
            .url(url)
            .method(request.httpMethod(), data?.toRequestBody(null, 0, data.size))
            .header("User-Agent", DESKTOP_USER_AGENT)

        var addedCookies = false
        val isYouTube = "youtube.com" in url || "youtu.be" in url || "googlevideo.com" in url
        if (isYouTube) {
            val existing = request.headers()["Cookie"]?.firstOrNull().orEmpty()
            if (existing.isBlank()) {
                cookieProvider()?.takeIf { it.isNotBlank() }?.let { cookie ->
                    builder.header("Cookie", cookie)
                    addedCookies = true
                }
            }
        }

        request.headers().forEach { (name, values) ->
            if (name.equals("Cookie", ignoreCase = true) && addedCookies) return@forEach
            builder.removeHeader(name)
            values.forEach { value -> builder.addHeader(name, value) }
        }

        return client.newCall(builder.build()).execute().use { r ->
            if (r.code == 429) {
                throw ReCaptchaException("The provider requested a captcha", request.url())
            }
            val effectiveCookies = (r.request.header("Cookie") ?: request.headers()["Cookie"]?.firstOrNull()).orEmpty()
            val setCookies = r.headers("Set-Cookie")
            if (isYouTube && effectiveCookies.isNotBlank() && setCookies.isNotEmpty()) {
                runCatching { setCookieConsumer(effectiveCookies, setCookies) }
            }
            val body = r.body?.string()
            Response(
                r.code,
                r.message,
                r.headers.toMultimap(),
                body,
                r.request.url.toString(),
            )
        }
    }
}

internal const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
