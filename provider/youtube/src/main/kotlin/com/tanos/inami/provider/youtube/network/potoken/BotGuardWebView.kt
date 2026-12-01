package com.tanos.inami.provider.youtube.network.potoken

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonPrimitive

internal class BotGuardWebView private constructor(
    private val webView: WebView,
    private val bridge: Bridge,
) {
    fun evaluate(script: String) {
        webView.evaluateJavascript(script, null)
    }

    suspend fun snapshot(challenge: BotGuardChallenge): String = bridge.call { id ->
        "inamiBotGuard.snapshot($id, ${challenge.globalName.asJs()}, ${challenge.program.asJs()})"
    }.let { webView.evaluateAndAwait(it) }

    suspend fun unlockMinter(integrityToken: String) {
        webView.evaluateAndAwait(bridge.call { id -> "inamiBotGuard.unlockMinter($id, ${integrityToken.asJs()})" })
    }

    suspend fun mint(identifier: String): String =
        webView.evaluateAndAwait(bridge.call { id -> "inamiBotGuard.mint($id, ${identifier.asJs()})" })

    fun destroy() {
        bridge.failAll("BotGuard page closed")
        webView.removeJavascriptInterface(BRIDGE_NAME)
        webView.stopLoading()
        webView.destroy()
    }

    private suspend fun WebView.evaluateAndAwait(call: Bridge.Call): String {
        evaluateJavascript(call.script, null)
        return call.result.await()
    }

    /** Receives results from the page. JavaScript calls these on a binder thread, through reflection, so not private. */
    internal class Bridge {
        class Call(val script: String, val result: CompletableDeferred<String>)

        private val pending = ConcurrentHashMap<Int, CompletableDeferred<String>>()
        private val ids = AtomicInteger()

        fun call(script: (id: Int) -> String): Call {
            val id = ids.incrementAndGet()
            val result = CompletableDeferred<String>()
            pending[id] = result
            result.invokeOnCompletion { pending.remove(id) }
            return Call(script(id), result)
        }

        fun failAll(message: String) {
            pending.values.forEach { it.completeExceptionally(BotGuardException(message)) }
        }

        @JavascriptInterface
        fun onResult(id: Int, value: String) {
            pending[id]?.complete(value)
        }

        @JavascriptInterface
        fun onError(id: Int, message: String) {
            pending[id]?.completeExceptionally(BotGuardException(message))
        }
    }

    companion object {
        private const val BRIDGE_NAME = "InamiBotGuardBridge"
        private const val PAGE = "<!DOCTYPE html><html lang=\"en\"><head><title></title></head><body></body></html>"

        /** Opens an empty page on YouTube's origin, where BotGuard expects to run. */
        @SuppressLint("SetJavaScriptEnabled")
        suspend fun open(context: Context): BotGuardWebView = suspendCancellableCoroutine { continuation ->
            val bridge = Bridge()
            val webView = WebView(context.applicationContext)
            webView.settings.javaScriptEnabled = true
            // The token is minted under the same identity every consumer sends, so headers never disagree.
            webView.settings.userAgentString = BotGuardProtocol.USER_AGENT
            webView.addJavascriptInterface(bridge, BRIDGE_NAME)
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    if (!continuation.isActive) return
                    view.evaluateJavascript(HARNESS, null)
                    continuation.resume(BotGuardWebView(view, bridge))
                }
            }
            continuation.invokeOnCancellation { webView.post { webView.destroy() } }
            webView.loadDataWithBaseURL("https://www.youtube.com/", PAGE, "text/html", "utf-8", null)
        }

        private fun String.asJs(): String = JsonPrimitive(this).toString()

        /**
         * Drives the VM the way YouTube's own page does: load the program, take the asynchronous snapshot that fills
         * the WebPO signal output, then turn the integrity token into a minter. Results go back through the bridge.
         */
        private val HARNESS = """
            (function () {
              var bridge = window.$BRIDGE_NAME;
              var state = { signal: [], mint: null };
              function fail(id, error) { bridge.onError(id, String((error && error.message) || error)); }
              function b64ToBytes(text) {
                var binary = atob(text.replace(/-/g, '+').replace(/_/g, '/').replace(/\./g, '='));
                var bytes = new Uint8Array(binary.length);
                for (var i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
                return bytes;
              }
              function bytesToWebSafe(bytes) {
                var binary = '';
                for (var i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
                return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_');
              }
              function noop() {}
              window.inamiBotGuard = {
                snapshot: function (id, globalName, program) {
                  try {
                    var vm = globalThis[globalName];
                    if (!vm || !vm.a) throw new Error('BotGuard VM unavailable');
                    state.signal = [];
                    var setUp = new Promise(function (resolve) {
                      vm.a(program, function (asyncSnapshot) { resolve(asyncSnapshot); }, true, undefined, noop,
                        [[], []], undefined, false, [noop, noop, noop, noop, noop]);
                    });
                    setUp.then(function (asyncSnapshot) {
                      asyncSnapshot(function (response) { bridge.onResult(id, response); },
                        [undefined, undefined, state.signal, undefined]);
                    }).catch(function (error) { fail(id, error); });
                  } catch (error) { fail(id, error); }
                },
                unlockMinter: function (id, integrityToken) {
                  try {
                    var getMinter = state.signal[0];
                    if (!getMinter) throw new Error('BotGuard gave no minter');
                    Promise.resolve(getMinter(b64ToBytes(integrityToken))).then(function (mint) {
                      if (typeof mint !== 'function') throw new Error('BotGuard minter is not a function');
                      state.mint = mint;
                      bridge.onResult(id, 'ok');
                    }).catch(function (error) { fail(id, error); });
                  } catch (error) { fail(id, error); }
                },
                mint: function (id, identifier) {
                  try {
                    if (!state.mint) throw new Error('BotGuard minter is locked');
                    Promise.resolve(state.mint(new TextEncoder().encode(identifier))).then(function (bytes) {
                      if (!(bytes instanceof Uint8Array)) throw new Error('BotGuard minted no bytes');
                      bridge.onResult(id, bytesToWebSafe(bytes));
                    }).catch(function (error) { fail(id, error); });
                  } catch (error) { fail(id, error); }
                }
              };
            })();
        """.trimIndent()
    }
}

internal class BotGuardException(message: String) : Exception(message)
