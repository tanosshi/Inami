package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.profile.ProfileViewModel
import com.tanos.inami.feature.shell.settings.accounts.AccountsSettings
import com.tanos.inami.feature.shell.settings.accounts.FallbackSettings
import com.tanos.inami.feature.shell.settings.accounts.SpotifySettings
import com.tanos.inami.feature.shell.settings.accounts.YouTubeSettings
import com.tanos.inami.feature.shell.settings.backup.BackupSettings
import com.tanos.inami.feature.shell.settings.data.DataSettings
import com.tanos.inami.feature.shell.settings.downloads.DownloadSettings
import com.tanos.inami.feature.shell.settings.help.DeveloperTools
import com.tanos.inami.feature.shell.settings.help.HelpSettings
import com.tanos.inami.feature.shell.settings.home.HomeTabsSettings
import com.tanos.inami.feature.shell.settings.library.LibrarySettings
import com.tanos.inami.feature.shell.settings.look.LookSettings
import com.tanos.inami.feature.shell.settings.lyrics.LyricsSettings
import com.tanos.inami.feature.shell.settings.playback.PlaybackSettings
import com.tanos.inami.feature.shell.settings.player.PlayerSettings
import com.tanos.inami.feature.shell.settings.remote.AndroidRemoteSettings
import com.tanos.inami.feature.shell.settings.songinfo.SongInfoDestination
import com.tanos.inami.feature.shell.settings.songinfo.SongInfoSettings
import com.tanos.inami.feature.shell.settings.translation.TranslationSettings
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.OnlineService
import com.tanos.inami.provider.ui.LocalProviders

/** What each settings page holds. Pages with a screen of their own never get here, see [SettingsRoute]. */
@Composable
internal fun SettingsPage(
    category: SettingsCategory,
    settings: AppSettings,
    viewModel: SettingsViewModel,
    accountActions: (OnlineService) -> OnlineAccountActions,
    onConnectAccount: (OnlineService) -> Unit,
    onOpen: (SettingsCategory, String?) -> Unit,
) {
    val links = LocalSettingsLinks.current
    val openPage: (SettingsCategory) -> Unit = { onOpen(it, null) }
    when (category) {
        SettingsCategory.LIBRARY -> LibrarySettings(settings, viewModel, openPage)
        SettingsCategory.METADATA -> SongInfoSettings(
            settings = settings,
            onOpen = links.songInfo,
            onOpenCategory = openPage,
            onOpenInspector = links.metadataInspector,
            onOnlineOnlyChange = viewModel::setAutoEnrichOnlineOnly,
            onBetterCoversChange = viewModel::setImproveStreamedAlbumCovers,
        )
        SettingsCategory.DOWNLOADS -> DownloadSettings(settings, viewModel, openPage)
        SettingsCategory.PLAYBACK -> PlaybackSettings(settings, viewModel)
        SettingsCategory.EXTERNAL_AUDIO -> AudioOutputPage(openPage)
        SettingsCategory.AMBIENCE -> AmbienceCategoryContent(onOpenNotificationStyle = links.notificationStyle)
        SettingsCategory.PERSONALIZATION -> LookSettings(settings, viewModel)
        SettingsCategory.HOME -> HomeTabsSettings(settings = settings, onOpenCategory = onOpen)
        SettingsCategory.PLAYER -> PlayerSettings(settings, viewModel, openPage)
        SettingsCategory.LYRICS -> LyricsSettings(settings, viewModel, openPage)
        SettingsCategory.TRANSLATION -> TranslationSettings(settings, viewModel)
        SettingsCategory.PROVIDERS -> AccountsPage(settings, viewModel, accountActions, links.connectLastFm, openPage)
        SettingsCategory.YOUTUBE_MUSIC -> {
            val connection by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
            YouTubeSettings(settings, connection, accountActions(OnlineService.YOUTUBE_MUSIC), onOpen)
        }
        SettingsCategory.SPOTIFY -> {
            val connection by viewModel.spotifyConnection.collectAsStateWithLifecycle()
            SpotifySettings(settings, connection, accountActions(OnlineService.SPOTIFY), openPage)
        }
        SettingsCategory.SOULSEEK -> LocalProviders.current.uis.forEach { it.SettingsPage() }
        SettingsCategory.TAILDRIVE -> TaildriveSettings(onOpenTaildrive = links.taildrive)
        SettingsCategory.LAST_FM -> LastFmSettings(settings, viewModel, links.connectLastFm)
        SettingsCategory.DISCORD -> DiscordSettingsContent(onOpenCoverSources = { links.songInfo(SongInfoDestination.COVERS) })
        SettingsCategory.FALLBACKS -> FallbackSettings(settings, onOpenSources = { openPage(SettingsCategory.PROVIDERS) })
        SettingsCategory.CROSS_SYNCING -> Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
            CrossSyncingSettingsContent(
                onOpenPlaylistSync = links.playlistSync,
                onConnectAccount = onConnectAccount,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SettingsCategory.REMOTE -> Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
            AndroidRemoteSettings(modifier = Modifier.fillMaxWidth())
        }
        SettingsCategory.NOTIFICATIONS -> NotificationsCategoryContent()
        SettingsCategory.NETWORKING -> DataSettings(settings, viewModel)
        SettingsCategory.BACKUP_SYNC -> BackupSettings(viewModel)
        SettingsCategory.DIAGNOSTICS -> HelpSettings(
            statsOn = settings.telemetryEnabled,
            onStatsChange = viewModel::setTelemetryEnabled,
            onOpenStats = links.stats,
            onOpenLogs = links.logs,
            onOpenAdaptive = { openPage(SettingsCategory.ADAPTIVE) },
            tools = DeveloperTools(
                openMetadataInspector = links.metadataInspector,
                openRecommendationAnalysis = links.recommendationAnalysis,
                openPerformanceLab = links.performanceLab,
                openDebug = links.debug,
            ),
        )
        SettingsCategory.ABOUT -> AboutSettings(onOpenCategory = onOpen)
        SettingsCategory.PLUGINS -> PluginsSettings()
        SettingsCategory.ADAPTIVE -> AdaptiveSettingsSection()
        SettingsCategory.EXPLORE,
        SettingsCategory.STORAGE,
        SettingsCategory.HEAD_GESTURES,
        SettingsCategory.WIDGETS,
        SettingsCategory.DEVICE_CAPABILITIES,
        -> Unit
    }
}

@Composable
private fun AccountsPage(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    accountActions: (OnlineService) -> OnlineAccountActions,
    onConnectLastFm: () -> Unit,
    onOpen: (SettingsCategory) -> Unit,
    profiles: ProfileViewModel = hiltViewModel(),
) {
    val profile by profiles.profileUiState.collectAsStateWithLifecycle()
    val youTube by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    val spotify by viewModel.spotifyConnection.collectAsStateWithLifecycle()
    AccountsSettings(
        settings = settings,
        profile = profile,
        youTube = youTube,
        spotify = spotify,
        accountActions = accountActions,
        onConnectLastFm = onConnectLastFm,
        onOpen = onOpen,
    )
}

@Composable
private fun AudioOutputPage(onOpen: (SettingsCategory) -> Unit) {
    SettingsNavigationRow(
        icon = settingsCategoryIcon(SettingsCategory.DEVICE_CAPABILITIES),
        title = stringResource(R.string.shell_device_capabilities),
        subtitle = stringResource(R.string.settings_formats_outputs_and_hi_res_readiness_on),
        onClick = { onOpen(SettingsCategory.DEVICE_CAPABILITIES) },
    )
    SettingsNavigationRow(
        icon = settingsCategoryIcon(SettingsCategory.HEAD_GESTURES),
        title = stringResource(R.string.shell_head_gestures),
        subtitle = stringResource(R.string.settings_nod_or_tilt_with_galaxy_buds_to),
        onClick = { onOpen(SettingsCategory.HEAD_GESTURES) },
    )
    ExternalAudioCategoryContent()
}
