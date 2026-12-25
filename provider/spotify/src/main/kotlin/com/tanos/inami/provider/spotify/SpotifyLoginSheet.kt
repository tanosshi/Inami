package com.tanos.inami.provider.spotify

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.provider.ui.LoginBrowserSheet
import com.tanos.inami.provider.ui.LoginSite

@Composable
internal fun SpotifyLoginSheet(onDismiss: () -> Unit, onLoggedIn: (String) -> Unit) {
    val haptic = LocalHapticController.current
    val handedOver = remember { booleanArrayOf(false) }
    LoginBrowserSheet(
        site = SpotifySite,
        note = "Your login stays encrypted on this phone. If Google sign-in doesn't open here, use your Spotify email and a code.",
        onDismiss = onDismiss,
        onPage = { url ->
            val session = if (handedOver[0] || Uri.parse(url).host != PLAYER_HOST) null else spotifySession()
            if (session != null) {
                handedOver[0] = true
                // The session lives in Inami from here on; the browser forgets it.
                forgetSpotifySession(CookieManager.getInstance())
                haptic.successPulse()
                onLoggedIn(session)
            }
        },
    )
}

private fun spotifySession(): String? = CookieManager.getInstance().getCookie(PLAYER_URL)?.split(';')?.map(String::trim)
    ?.firstOrNull { it.startsWith("$SESSION_COOKIE=") && it.length > SESSION_COOKIE.length + 1 }

/** Only Spotify's cookies go; the same store may hold a YouTube Music sign-in that isn't finished yet. */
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

private const val PLAYER_HOST = "open.spotify.com"
private const val PLAYER_URL = "https://$PLAYER_HOST"
private const val SESSION_COOKIE = "sp_dc"
private val SPOTIFY_URLS = listOf(PLAYER_URL, "https://accounts.spotify.com", "https://www.spotify.com")

private val SpotifySite = LoginSite(
    name = "Spotify",
    startUrl = "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F",
    // Spotify and the accounts it lets people sign in with.
    hosts = listOf("spotify.com", "google.com", "youtube.com", "gstatic.com", "facebook.com", "apple.com", "recaptcha.net"),
    userAgent = { it.replace("; wv", "").replace(Regex("""Version/\S+ """), "") },
    // A session left from an earlier login would sign the old account in again without asking.
    prepare = ::forgetSpotifySession,
)
