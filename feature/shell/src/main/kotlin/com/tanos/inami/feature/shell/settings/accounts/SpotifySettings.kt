package com.tanos.inami.feature.shell.settings.accounts

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.feature.shell.R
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
            title = stringResource(R.string.settings_youtube_is_off),
            subtitle = stringResource(R.string.settings_your_spotify_songs_play_from_youtube),
            actionLabel = stringResource(R.string.shell_turn_on),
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
            stringResource(R.string.settings_your_spotify_playlists_played_from)
        } else {
            stringResource(R.string.settings_your_spotify_playlists_played_from_2)
        },
    )
    SettingsSubheader(stringResource(R.string.settings_more))
    SettingsNavigationRow(
        icon = Icons.Rounded.Sync,
        title = SettingsCategory.CROSS_SYNCING.title,
        subtitle = if (settings.crossSyncEnabled) stringResource(R.string.settings_on_2) else stringResource(R.string.settings_off),
        onClick = { onOpen(SettingsCategory.CROSS_SYNCING) },
    )
}
