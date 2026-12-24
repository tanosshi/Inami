package com.tanos.inami.feature.shell.settings.accounts

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.feature.shell.settings.OnlineAccountActions
import com.tanos.inami.feature.shell.settings.OnlineAccountCard
import com.tanos.inami.feature.shell.settings.SettingsActionRow
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.YouTubeLogo
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.OnlineService

/** Spotify only gives playlists, so its page says that the songs come from YouTube and turns that on with the sign-in. */
@Composable
internal fun SpotifySettings(
    settings: AppSettings,
    connection: YouTubeMusicConnection,
    account: OnlineAccountActions,
    onOpen: (SettingsCategory) -> Unit,
) {
    val turnOnYouTube = rememberTurnOnYouTube()
    val youTubeOn = settings.streamingEnabled
    if (connection is YouTubeMusicConnection.Connected && !youTubeOn) {
        SettingsActionRow(
            title = "YouTube is off",
            subtitle = "Your Spotify songs play from YouTube",
            actionLabel = "Turn on",
            onClick = { turnOnYouTube {} },
            icon = YouTubeLogo,
        )
    }
    OnlineAccountCard(
        service = OnlineService.SPOTIFY,
        connection = connection,
        actions = if (youTubeOn) {
            account
        } else {
            OnlineAccountActions(
                onBrowserLogin = { turnOnYouTube(account.onBrowserLogin) },
                onCookieFile = { turnOnYouTube(account.onCookieFile) },
                onRefresh = account.onRefresh,
                onDisconnect = account.onDisconnect,
            )
        },
        intro = if (youTubeOn) {
            "Your Spotify playlists, played from YouTube."
        } else {
            "Your Spotify playlists, played from YouTube. This turns YouTube on."
        },
    )
    SettingsSubheader("More")
    SettingsNavigationRow(
        icon = Icons.Rounded.Sync,
        title = SettingsCategory.CROSS_SYNCING.title,
        subtitle = if (settings.crossSyncEnabled) "On" else "Off",
        onClick = { onOpen(SettingsCategory.CROSS_SYNCING) },
    )
}
