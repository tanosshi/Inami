package com.tanos.inami.provider.scrapers.fetchers

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.network.http.NetworkAccessPolicy
import com.tanos.inami.network.http.sanitizeHttpPath
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener

internal data class RawShout(val user: String, val text: String, val avatar: String, val date: String)

internal sealed interface BrowserPage<out T> {
    data class Loaded<T>(val content: T) : BrowserPage<T>
    data object NotFound : BrowserPage<Nothing>
    data object RateLimited : BrowserPage<Nothing>
    data class Failed(val reason: String) : BrowserPage<Nothing>
}

internal fun interface ShoutboxBrowser {
    suspend fun read(url: String): BrowserPage<List<RawShout>>
}

internal fun interface ProfilePictureBrowser {
    suspend fun readPicture(profileUrl: String): BrowserPage<String>
}

internal class WebViewShoutboxBrowser(
    private val context: Context,
    private val networkAccess: NetworkAccessPolicy,
) : ShoutboxBrowser, ProfilePictureBrowser {
    private val mutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private var idleClose: Runnable? = null
    private var lastLoadEndMs = Long.MIN_VALUE / 2
    private var providerLoaded = false

    override suspend fun read(url: String): BrowserPage<List<RawShout>> = load(url, SNAPSHOT_SCRIPT) { it.shouts() }

    override suspend fun readPicture(profileUrl: String): BrowserPage<String> = load(profileUrl, PICTURE_SCRIPT) { it.optString("a") }

    private suspend fun <T> load(url: String, script: String, content: (JSONObject) -> T): BrowserPage<T> = mutex.withLock {
        val wait = lastLoadEndMs + MIN_INTERVAL_MS - SystemClock.elapsedRealtime()
        if (wait > 0) delay(wait)
        if (networkAccess.isOffline) return@withLock BrowserPage.Failed(NetworkAccessPolicy.OFFLINE_MESSAGE)
        loadWebViewProvider()
        try {
            withContext(Dispatchers.Main) {
                withTimeoutOrNull(LOAD_TIMEOUT_MS) { readOnMain(url, script, content) }
                    ?: BrowserPage.Failed("Last.fm browser check timed out")
            }
        } finally {
            lastLoadEndMs = SystemClock.elapsedRealtime()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun <T> readOnMain(url: String, script: String, content: (JSONObject) -> T): BrowserPage<T> {
        val webView = obtainWebView() ?: return BrowserPage.Failed("WebView unavailable")
        val frame = MainFrameState()
        var keepForReuse = false
        try {
            webView.stopLoading()
            webView.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val url = request.url
                    if (!request.isForMainFrame && !isNeededSubresource(url)) return blockedResponse()
                    if (url.scheme == "http" || url.scheme == "https") {
                        val screen = PerfDiagnostics.quote(PerfDiagnostics.currentScreen)
                        PerfDiagnostics.event("http") {
                            "ms=- ttfbMs=- connectMs=0 dnsMs=- tlsMs=- requestMs=- code=0 bytes=0 sentBytes=0 exchanges=1 " +
                                "protocol=- cache=0 method=${request.method.orEmpty()} host=${url.host.orEmpty()} " +
                                "httpPath=${PerfDiagnostics.quote(sanitizeHttpPath(url.encodedPath.orEmpty(), url.host.orEmpty()))} " +
                                "transport=webview origin=shoutbox_webview module=provider.scrapers " +
                                "main=${if (request.isForMainFrame) 1 else 0} screen=$screen screenStart=$screen"
                        }
                    }
                    return null
                }

                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                    if (request.isForMainFrame) frame.httpStatus = response.statusCode
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) frame.error = error.description?.toString().orEmpty().ifBlank { "network error" }
                }
            }
            webView.loadUrl(url)
            var unrecognized = 0
            while (true) {
                delay(POLL_MS)
                frame.error?.let { return BrowserPage.Failed("Last.fm page failed: $it") }
                when (frame.httpStatus) {
                    404 -> {
                        keepForReuse = true
                        return BrowserPage.NotFound
                    }
                    429 -> {
                        keepForReuse = true
                        return BrowserPage.RateLimited
                    }
                }
                val snapshot = webView.evaluate(script)?.let(::JSONObject) ?: continue
                when (snapshot.optString("s")) {
                    "limited" -> {
                        keepForReuse = true
                        return BrowserPage.RateLimited
                    }
                    "ok" -> {
                        keepForReuse = true
                        return BrowserPage.Loaded(content(snapshot))
                    }
                    "other" -> if (++unrecognized >= UNRECOGNIZED_POLLS) {
                        return BrowserPage.Failed("unrecognized Last.fm page \"${snapshot.optString("t")}\"")
                    }
                    else -> unrecognized = 0
                }
            }
        } finally {
            if (keepForReuse) {
                scheduleIdleClose()
            } else {
                destroyWebView()
            }
        }
    }

    /**
     * The first WebView in the process loads Chromium, which blocked the main thread for up to 300 ms. Asking for the
     * default user agent loads the same provider, and that call is allowed off the main thread.
     */
    private suspend fun loadWebViewProvider() {
        if (providerLoaded) return
        withContext(Dispatchers.IO) { runCatching { WebSettings.getDefaultUserAgent(context.applicationContext) } }
        providerLoaded = true
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun obtainWebView(): WebView? {
        idleClose?.let { mainHandler.removeCallbacks(it) }
        idleClose = null
        webView?.let { return it }
        val created = try {
            WebView(context.applicationContext)
        } catch (error: RuntimeException) {
            return null
        }
        created.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadsImagesAutomatically = false
            blockNetworkImage = true
        }
        webView = created
        return created
    }

    private fun scheduleIdleClose() {
        idleClose?.let { mainHandler.removeCallbacks(it) }
        val close = Runnable { destroyWebView() }
        idleClose = close
        mainHandler.postDelayed(close, IDLE_CLOSE_MS)
    }

    private fun destroyWebView() {
        idleClose?.let { mainHandler.removeCallbacks(it) }
        idleClose = null
        val open = webView ?: return
        webView = null
        open.stopLoading()
        open.destroy()
    }

    private suspend fun WebView.evaluate(script: String): String? = suspendCancellableCoroutine { continuation ->
        evaluateJavascript(script) { raw ->
            continuation.resume(runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull())
        }
    }

    private fun isNeededSubresource(url: Uri): Boolean {
        val host = url.host ?: return false
        if (!host.endsWith(LASTFM_HOST)) return false
        val path = url.encodedPath.orEmpty()
        return BLOCKED_EXTENSIONS.none(path::endsWith)
    }

    private fun blockedResponse() =
        WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    private fun JSONObject.shouts(): List<RawShout> {
        val items = optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { index ->
            items.optJSONObject(index)?.let {
                RawShout(it.optString("u"), it.optString("t"), it.optString("a"), it.optString("d"))
            }
        }
    }

    private class MainFrameState {
        @Volatile var httpStatus: Int? = null
        @Volatile var error: String? = null
    }

    private companion object {
        const val MIN_INTERVAL_MS = 4_000L
        const val LOAD_TIMEOUT_MS = 25_000L
        const val POLL_MS = 400L
        const val UNRECOGNIZED_POLLS = 5
        const val IDLE_CLOSE_MS = 180_000L
        const val LASTFM_HOST = "last.fm"
        val BLOCKED_EXTENSIONS = listOf(".css", ".json", ".woff", ".woff2", ".ttf", ".png", ".jpg", ".jpeg", ".gif", ".svg", ".webp", ".ico")

        const val PAGE_CHECKS = """
              var d = document;
              if (d.readyState !== 'complete' || d.title === 'Client Challenge' ||
                  d.querySelector('script[src*="/_fs-ch-"]')) return JSON.stringify({ s: 'wait' });
              if (/rate limited/i.test(d.title)) return JSON.stringify({ s: 'limited' });
        """

        /** Only the header shows the account itself; the shouts below it carry other people's pictures. */
        val PICTURE_SCRIPT = """
            (function () {
              $PAGE_CHECKS
              var picture = d.querySelector('.header-avatar img[src*="/i/u/"]');
              return JSON.stringify({ s: picture ? 'ok' : 'other', t: d.title, a: picture ? picture.src : '' });
            })()
        """.trimIndent()

        val SNAPSHOT_SCRIPT = """
            (function () {
              $PAGE_CHECKS
              var items = d.querySelectorAll('li.shout-list-item'), out = [];
              for (var i = 0; i < items.length; i++) {
                var li = items[i], user = li.querySelector('.link-block-target'), body = li.querySelector('.shout-body'),
                    avatar = li.querySelector('img[src*="avatar"]'), time = li.querySelector('time[datetime]');
                out.push({
                  u: user ? user.textContent.trim() : '',
                  t: body ? (body.innerText || body.textContent || '') : '',
                  a: avatar ? avatar.getAttribute('src') || '' : '',
                  d: time ? time.getAttribute('datetime') || '' : ''
                });
              }
              var text = d.body ? d.body.textContent : '';
              var known = items.length > 0 || !!d.querySelector('.shout-list, .shoutbox-empty') ||
                  /no shouts yet|aren.t any shouts/i.test(text);
              return JSON.stringify({ s: known ? 'ok' : 'other', t: d.title, items: out });
            })()
        """.trimIndent()
    }
}
