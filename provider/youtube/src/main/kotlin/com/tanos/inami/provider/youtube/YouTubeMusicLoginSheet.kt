package com.tanos.inami.provider.youtube

import android.net.Uri
import android.webkit.CookieManager
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.provider.ui.LoginBrowserSheet
import com.tanos.inami.provider.ui.LoginSite

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun YouTubeMusicLoginSheet(
    onDismiss: () -> Unit,
    onUseLogin: (String) -> Unit,
) {
    val haptic = LocalHapticController.current
    var signedIn by rememberSaveable { mutableStateOf(false) }
    LoginBrowserSheet(
        site = YouTubeMusicSite,
        note = "Complete sign-in below, open YouTube Music, then tap Use this account. Cookies are encrypted on this device.",
        onDismiss = onDismiss,
        onPage = { url -> signedIn = Uri.parse(url).host == MUSIC_HOST && SIGN_IN_COOKIE in musicCookies() },
    ) {
        Button(
            onClick = {
                haptic.quickClick()
                CookieManager.getInstance().flush()
                onUseLogin(musicCookies())
            },
            enabled = signedIn,
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) { Text(if (signedIn) "Use this account" else "Sign in first") }
    }
}

private fun musicCookies(): String = CookieManager.getInstance().getCookie("https://$MUSIC_HOST").orEmpty()

private const val MUSIC_HOST = "music.youtube.com"
private const val SIGN_IN_COOKIE = "PAPISID="

private val YouTubeMusicSite = LoginSite(
    name = "YouTube Music",
    startUrl = "https://$MUSIC_HOST",
    userAgent = {
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    },
)
