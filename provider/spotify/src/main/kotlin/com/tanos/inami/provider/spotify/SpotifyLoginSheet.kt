package com.tanos.inami.provider.spotify

import android.annotation.SuppressLint
import android.net.Uri
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController

private enum class LoginPage { LOADING, READY, FAILED }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SpotifyLoginSheet(onDismiss: () -> Unit, onLoggedIn: (String) -> Unit) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val currentOnLoggedIn by rememberUpdatedState(onLoggedIn)
    var page by remember { mutableStateOf(LoginPage.LOADING) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Log in to Spotify", style = MaterialTheme.typography.titleLargeEmphasized)
            Text(
                "Your login stays encrypted on this phone. If Google sign-in doesn't open here, use your Spotify email and a code.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(Modifier.fillMaxWidth().height(520.dp), contentAlignment = Alignment.Center) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        loginWebView(
                            view = WebView(context),
                            onPage = { page = it },
                            onSession = { session ->
                                haptic.successPulse()
                                currentOnLoggedIn(session)
                            },
                        ).also { webView = it }
                    },
                    onRelease = { view ->
                        view.stopLoading()
                        view.destroy()
                    },
                )
                androidx.compose.animation.AnimatedVisibility(
                    visible = page != LoginPage.READY,
                    enter = fadeIn(motion.effects()),
                    exit = fadeOut(motion.fastEffects()),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.extraLarge) {
                        Column(
                            Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (page == LoginPage.FAILED) {
                                Text("Spotify's sign-in page didn't load.", style = MaterialTheme.typography.titleMediumEmphasized)
                                FilledTonalButton(
                                    onClick = {
                                        haptic.quickClick()
                                        page = LoginPage.LOADING
                                        webView?.loadUrl(LOGIN_URL)
                                    },
                                    shapes = ButtonDefaults.shapes(),
                                ) { Text("Try again") }
                            } else {
                                LoadingIndicator(Modifier.semantics { contentDescription = "Loading Spotify's sign-in page" })
                            }
                        }
                    }
                }
            }
            TextButton(
                onClick = {
                    haptic.quickClick()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) { Text("Cancel") }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
private fun loginWebView(view: WebView, onPage: (LoginPage) -> Unit, onSession: (String) -> Unit): WebView = view.apply {
    val cookies = CookieManager.getInstance()
    // A session left from an earlier login would sign the old account in again without asking.
    forgetSpotifySession(cookies)
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(Regex("""Version/\S+ """), "")
    cookies.setAcceptCookie(true)
    cookies.setAcceptThirdPartyCookies(this, true)
    webViewClient = object : WebViewClient() {
        private var done = false
        private var failed = false

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = !isLoginPage(request.url)

        override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
            failed = false
            finishIfSignedIn(view, url)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            finishIfSignedIn(view, url)
            if (!done) onPage(if (failed) LoginPage.FAILED else LoginPage.READY)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame) return
            // Host only: sign-in addresses carry account data.
            Log.w(TAG, "page failed: ${request.url.host}, code ${error.errorCode}")
            failed = true
        }

        private fun finishIfSignedIn(view: WebView, url: String?) {
            if (done || url == null || Uri.parse(url).host != PLAYER_HOST) return
            val session = cookies.getCookie(PLAYER_URL)?.split(';')?.map(String::trim)
                ?.firstOrNull { it.startsWith("$SESSION_COOKIE=") }?.takeIf { it.length > SESSION_COOKIE.length + 1 } ?: return
            done = true
            onPage(LoginPage.LOADING)
            view.stopLoading()
            // The session lives in Inami from here on; the browser forgets it.
            forgetSpotifySession(cookies)
            Log.i(TAG, "signed in")
            onSession(session)
        }
    }
    setOnTouchListener { touched, _ ->
        touched.parent?.requestDisallowInterceptTouchEvent(true)
        false
    }
    loadUrl(LOGIN_URL)
}

/** Only Spotify's cookies go; the same store holds the YouTube Music login. */
private fun forgetSpotifySession(cookies: CookieManager) {
    SPOTIFY_URLS.forEach { url ->
        cookies.getCookie(url)?.split(';')?.map { it.substringBefore('=').trim() }?.filter(String::isNotEmpty)?.forEach { name ->
            val expired = "$name=; Max-Age=0; Path=/; Secure"
            cookies.setCookie(url, expired)
            cookies.setCookie(url, "$expired; Domain=.spotify.com")
        }
        WebStorage.getInstance().deleteOrigin(url)
    }
    cookies.flush()
}

private fun isLoginPage(uri: Uri): Boolean {
    val host = uri.host?.lowercase() ?: return false
    return uri.scheme == "https" && LOGIN_HOSTS.any { host == it || host.endsWith(".$it") }
}

private const val TAG = "SpotifyLogin"
private const val PLAYER_HOST = "open.spotify.com"
private const val PLAYER_URL = "https://$PLAYER_HOST"
private const val LOGIN_URL = "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
private const val SESSION_COOKIE = "sp_dc"
private val SPOTIFY_URLS = listOf(PLAYER_URL, "https://accounts.spotify.com", "https://www.spotify.com")

private val LOGIN_HOSTS = listOf("spotify.com", "google.com", "youtube.com", "gstatic.com", "facebook.com", "apple.com", "recaptcha.net")
