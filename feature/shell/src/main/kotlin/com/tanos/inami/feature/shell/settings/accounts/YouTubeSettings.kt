package com.tanos.inami.feature.shell.settings.accounts

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.feature.shell.R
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
        title = stringResource(R.string.settings_youtube),
        subtitle = stringResource(R.string.settings_search_stream_and_download_without_an),
        checked = on,
        onCheckedChange = { wantOn -> if (wantOn) turnOn {} else viewModel.setStreamingEnabled(false) },
        optimistic = false,
    )
    SettingsRevealedRows(visible = on || connection !is YouTubeMusicConnection.Disconnected) {
        SettingsSubheader(stringResource(R.string.settings_account))
        OnlineAccountCard(
            service = OnlineService.YOUTUBE_MUSIC,
            connection = connection,
            actions = account,
            intro = stringResource(R.string.settings_optional_adds_your_youtube_music),
        )
    }
    SettingsRevealedRows(visible = on) {
        SettingsSubheader(stringResource(R.string.settings_search_results))
        SwitchRow(
            title = stringResource(R.string.settings_strict_search),
            subtitle = stringResource(R.string.settings_stricter_matching_after_the_top_3_results),
            checked = settings.strictYouTubeSearchEnabled,
            onCheckedChange = viewModel::setStrictYouTubeSearchEnabled,
        )
        SwitchRow(
            title = stringResource(R.string.settings_ensure_results_are_music),
            subtitle = stringResource(R.string.settings_hide_videos_and_non_songs),
            checked = settings.ensureYouTubeMusicResults,
            onCheckedChange = viewModel::setEnsureYouTubeMusicResults,
        )
        SponsorBlockSettingsRows(settings.sponsorBlock)

        SettingsSubheader(stringResource(R.string.settings_more))
        OpenYouTubeLinksRow()
        SettingsNavigationRow(
            icon = Icons.Rounded.Healing,
            title = SettingsCategory.FALLBACKS.title,
            subtitle = if (settings.streamingFallbacks.enabled) stringResource(R.string.settings_tries_other_sources) else stringResource(R.string.settings_stays_with_youtube),
            onClick = { onOpen(SettingsCategory.FALLBACKS, null) },
        )
        SettingsNavigationRow(
            icon = Icons.Rounded.CloudDownload,
            title = stringResource(R.string.settings_offline_downloads),
            subtitle = when {
                !connected -> stringResource(R.string.settings_available_once_your_account_is_linked)
                settings.youtubeMusicAutoDownloadPlaylists || settings.youtubeMusicAutoDownloadLiked -> stringResource(R.string.settings_on_in_downloads)
                else -> stringResource(R.string.settings_off_in_downloads)
            },
            onClick = { onOpen(SettingsCategory.DOWNLOADS, SettingsSearchId.AUTO_DOWNLOAD_PLAYLISTS.name) },
        )
        SettingsNavigationRow(
            icon = Icons.Rounded.PlayCircle,
            title = stringResource(R.string.settings_autoplay_and_mixes),
            subtitle = if (settings.autoplaySimilarSongs) stringResource(R.string.settings_on_in_playback) else stringResource(R.string.settings_off_in_playback),
            onClick = { onOpen(SettingsCategory.PLAYBACK, SettingsSearchId.AUTOPLAY_ONLINE_RECOMMENDATIONS.name) },
        )
        SettingsNavigationRow(
            icon = Icons.Rounded.Sync,
            title = SettingsCategory.CROSS_SYNCING.title,
            subtitle = if (settings.crossSyncEnabled) stringResource(R.string.settings_on_2) else stringResource(R.string.settings_off),
            onClick = { onOpen(SettingsCategory.CROSS_SYNCING, null) },
        )

        SettingsAdvancedSection(stateKey = "youtube", titles = AdvancedTitles) {
            YtDlpUpdateRow()
            YtDlpCustomFlagsRow(value = settings.ytDlpCustomArguments, onValueChange = viewModel::setYtDlpCustomArguments)
            SettingsSliderRow(
                title = stringResource(R.string.settings_songs_prepared_ahead),
                value = settings.newPipeResolveAmount.toFloat(),
                valueRange = 1f..24f,
                steps = 22,
                valueLabel = { "${it.roundToInt()}" },
                onValueCommit = { viewModel.setNewPipeResolveAmount(it.roundToInt()) },
                subtitle = stringResource(R.string.settings_search_and_playlist_songs_made_ready),
            )
        }
    }
}

private val AdvancedTitles = setOf("YouTube toolkit", "yt-dlp flags", "Songs prepared ahead")
