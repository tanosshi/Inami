package com.tanos.inami.feature.shell.settings.accounts

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.feature.shell.settings.OnlineAccountActions
import com.tanos.inami.feature.shell.settings.OnlineAccountCard
import com.tanos.inami.feature.shell.settings.OpenYouTubeLinksRow
import com.tanos.inami.feature.shell.settings.SettingsAdvancedSection
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsSearchId
import com.tanos.inami.feature.shell.settings.SettingsSliderRow
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SponsorBlockSettingsRows
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.YtDlpCustomFlagsRow
import com.tanos.inami.feature.shell.settings.YtDlpUpdateRow
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.OnlineService
import kotlin.math.roundToInt

/** Everything about YouTube. Without it on, only its switch shows, and the account when one is still linked. */
@Composable
internal fun YouTubeSettings(
    settings: AppSettings,
    connection: YouTubeMusicConnection,
    account: OnlineAccountActions,
    onOpen: (SettingsCategory, String?) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val on = settings.streamingEnabled
    val connected = connection is YouTubeMusicConnection.Connected
    val turnOn = rememberTurnOnYouTube(viewModel)
    SwitchRow(
        title = "YouTube",
        subtitle = "Search, stream and download without an account",
        checked = on,
        onCheckedChange = { wantOn -> if (wantOn) turnOn {} else viewModel.setStreamingEnabled(false) },
        optimistic = false,
    )
    SettingsRevealedRows(visible = on || connection !is YouTubeMusicConnection.Disconnected) {
        SettingsSubheader("Account")
        OnlineAccountCard(
            service = OnlineService.YOUTUBE_MUSIC,
            connection = connection,
            actions = account,
            intro = "Optional. Adds your YouTube Music playlists and liked songs.",
        )
    }
    SettingsRevealedRows(visible = on) {
        SettingsSubheader("Search results")
        SwitchRow(
            title = "Strict search",
            subtitle = "Stricter matching after the top 3 results",
            checked = settings.strictYouTubeSearchEnabled,
            onCheckedChange = viewModel::setStrictYouTubeSearchEnabled,
        )
        SwitchRow(
            title = "Ensure results are music",
            subtitle = "Hide videos and non-songs",
            checked = settings.ensureYouTubeMusicResults,
            onCheckedChange = viewModel::setEnsureYouTubeMusicResults,
        )
        SponsorBlockSettingsRows(settings.sponsorBlock)

        SettingsSubheader("More")
        OpenYouTubeLinksRow()
        SettingsNavigationRow(
            icon = Icons.Rounded.Healing,
            title = SettingsCategory.FALLBACKS.title,
            subtitle = if (settings.streamingFallbacks.enabled) "Tries other sources" else "Stays with YouTube",
            onClick = { onOpen(SettingsCategory.FALLBACKS, null) },
        )
        SettingsNavigationRow(
            icon = Icons.Rounded.CloudDownload,
            title = "Offline downloads",
            subtitle = when {
                !connected -> "Available once your account is linked"
                settings.youtubeMusicAutoDownloadPlaylists || settings.youtubeMusicAutoDownloadLiked -> "On · in Downloads"
                else -> "Off · in Downloads"
            },
            onClick = { onOpen(SettingsCategory.DOWNLOADS, SettingsSearchId.AUTO_DOWNLOAD_PLAYLISTS.name) },
        )
        SettingsNavigationRow(
            icon = Icons.Rounded.PlayCircle,
            title = "Autoplay and mixes",
            subtitle = if (settings.autoplaySimilarSongs) "On · in Playback" else "Off · in Playback",
            onClick = { onOpen(SettingsCategory.PLAYBACK, SettingsSearchId.AUTOPLAY_ONLINE_RECOMMENDATIONS.name) },
        )
        SettingsNavigationRow(
            icon = Icons.Rounded.Sync,
            title = SettingsCategory.CROSS_SYNCING.title,
            subtitle = if (settings.crossSyncEnabled) "On" else "Off",
            onClick = { onOpen(SettingsCategory.CROSS_SYNCING, null) },
        )

        SettingsAdvancedSection(stateKey = "youtube", titles = AdvancedTitles) {
            YtDlpUpdateRow()
            YtDlpCustomFlagsRow(value = settings.ytDlpCustomArguments, onValueChange = viewModel::setYtDlpCustomArguments)
            SettingsSliderRow(
                title = "Songs prepared ahead",
                value = settings.newPipeResolveAmount.toFloat(),
                valueRange = 1f..24f,
                steps = 22,
                valueLabel = { "${it.roundToInt()}" },
                onValueCommit = { viewModel.setNewPipeResolveAmount(it.roundToInt()) },
                subtitle = "Search and playlist songs made ready before you tap one",
            )
        }
    }
}

private val AdvancedTitles = setOf("YouTube toolkit", "yt-dlp flags", "Songs prepared ahead")
