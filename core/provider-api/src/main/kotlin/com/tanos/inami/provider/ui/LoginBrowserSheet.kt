package com.tanos.inami.provider.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState

/** What differs between the services' sign-in pages. */
class LoginSite(
    val name: String,
    val startUrl: String,
    /** Hosts the page may lead to, with their subdomains; null allows every host. */
    val hosts: List<String>? = null,
    val userAgent: (String) -> String,
    /** Runs once per sign-in, before the page loads. */
    val prepare: (CookieManager) -> Unit = {},
)

private enum class LoginPage { LOADING, READY, FAILED }

/** Holds the page while the screen is rebuilt, so turning the phone doesn't start the sign-in over. */
internal class LoginBrowser : ViewModel() {
    private var webView: WebView? = null
    private var prepared = false
    private var page by mutableStateOf(LoginPage.LOADING)

    /** Goes up when the page needs a new view because its process died. */
    var generation by mutableIntStateOf(0)
        private set
    val isLoading: Boolean get() = page == LoginPage.LOADING
    val hasFailed: Boolean get() = page == LoginPage.FAILED
    var onPage: (String) -> Unit = {}

    fun view(context: Context, site: LoginSite): WebView {
        webView?.let { kept ->
            (kept.context as MutableContextWrapper).baseContext = context
            (kept.parent as? ViewGroup)?.removeView(kept)
            return kept
        }
        return create(context, site).also { webView = it }
    }

    /** Lets go of the screen that is being rebuilt, unless the new one already took over. */
    fun leave(activity: Activity) {
        val wrapper = webView?.context as? MutableContextWrapper ?: return
        if (wrapper.baseContext.activity() === activity) wrapper.baseContext = activity.applicationContext
    }

    fun retry(site: LoginSite) {
        page = LoginPage.LOADING
        val view = webView
        if (view == null) generation++ else view.loadUrl(site.startUrl)
    }

    fun close() {
        webView?.run {
            stopLoading()
            (parent as? ViewGroup)?.removeView(this)
            destroy()
        }
        webView = null
        prepared = false
        page = LoginPage.LOADING
        onPage = {}
    }

    override fun onCleared() = close()

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun create(context: Context, site: LoginSite): WebView = WebView(MutableContextWrapper(context)).apply {
        // Without an exact height WebView lays pages out as if they were 0 px high, which leaves full-height pages empty.
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val cookies = CookieManager.getInstance()
        if (!prepared) site.prepare(cookies)
        prepared = true
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.userAgentString = site.userAgent(settings.userAgentString)
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(this, true)
        webChromeClient = WebChromeClient()
        webViewClient = client(site)
        setOnTouchListener { touched, _ ->
            touched.parent?.requestDisallowInterceptTouchEvent(true)
            false
        }
        loadUrl(site.startUrl)
    }

    private fun client(site: LoginSite) = object : WebViewClient() {
        private var failed = false

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val allowed = site.hosts == null || request.url.isOn(site.hosts)
            if (!allowed) Log.w(TAG, "${site.name}: blocked ${request.url.host}")
            return !allowed
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            failed = false
            onPage(url.orEmpty())
        }

        override fun onPageFinished(view: WebView, url: String?) {
            // Host only: sign-in addresses carry account data.
            Log.i(TAG, "${site.name}: page loaded: ${url?.let { Uri.parse(it).host }}")
            page = if (failed) LoginPage.FAILED else LoginPage.READY
            onPage(url.orEmpty())
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame) return
            Log.w(TAG, "${site.name}: page failed: ${request.url.host}, code ${error.errorCode}")
            failed = true
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
            if (!request.isForMainFrame) return
            Log.w(TAG, "${site.name}: page failed: ${request.url.host}, HTTP ${errorResponse.statusCode}")
        }

        // Left unhandled, a dead page process takes the whole app down.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            Log.w(TAG, "${site.name}: page process gone, crashed=${detail.didCrash()}")
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
            if (webView === view) webView = null
            page = LoginPage.FAILED
            return true
        }
    }
}

/** A service's own sign-in page in a sheet. [onPage] gets every address it opens. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoginBrowserSheet(
    site: LoginSite,
    note: String,
    onDismiss: () -> Unit,
    onPage: (String) -> Unit,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    val haptic = LocalHapticController.current
    val activity = LocalActivity.current
    val browser = viewModel(key = "login:${site.name}") { LoginBrowser() }
    browser.onPage = onPage
    DisposableEffect(browser, activity) {
        onDispose {
            if (activity?.isChangingConfigurations == true) browser.leave(activity) else browser.close()
        }
    }
    val isShort = LocalConfiguration.current.screenHeightDp < SHORT_SCREEN_DP
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!isShort) {
                Text("Sign in to ${site.name}", style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(Modifier.weight(1f, fill = false).fillMaxWidth().height(520.dp)) {
                key(browser.generation) {
                    AndroidView(modifier = Modifier.fillMaxSize(), factory = { context -> browser.view(context, site) })
                }
                LoginPageCover(browser, site)
            }
            actions()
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoginPageCover(browser: LoginBrowser, site: LoginSite) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = browser.isLoading || browser.hasFailed,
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
                if (browser.hasFailed) {
                    Text("${site.name}'s sign-in page didn't load.", style = MaterialTheme.typography.titleMediumEmphasized)
                    FilledTonalButton(
                        onClick = {
                            haptic.quickClick()
                            browser.retry(site)
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Try again") }
                } else {
                    LoadingIndicator(Modifier.semantics { contentDescription = "Loading ${site.name}'s sign-in page" })
                }
            }
        }
    }
}

private fun Uri.isOn(hosts: List<String>): Boolean {
    val name = host?.lowercase() ?: return false
    return scheme == "https" && hosts.any { name == it || name.endsWith(".$it") }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

private const val TAG = "AccountLogin"
private const val SHORT_SCREEN_DP = 480
