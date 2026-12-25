package com.tanos.inami.feature.shell.settings.downloads

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.downloadFolderPickerStart
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsActionRow
import com.tanos.inami.feature.shell.settings.SettingsAdvancedSection
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsChoiceCard
import com.tanos.inami.feature.shell.settings.SettingsSliderRow
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.YouTubeMusicAutoDownloadRows
import com.tanos.inami.feature.shell.settings.YouTubeMusicDownloadActions
import com.tanos.inami.feature.shell.settings.readableTreeUri
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.MAX_CONCURRENT_DOWNLOADS
import com.tanos.inami.model.MIN_CONCURRENT_DOWNLOADS
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.effectiveDownloadSource
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import kotlin.math.roundToInt

internal const val DOWNLOAD_SOURCE_TITLE = "Download source"
internal const val IMPORTED_PLAYLISTS_TITLE = "Keep songs of imported playlists"

@Composable
internal fun DownloadSettings(settings: AppSettings, viewModel: SettingsViewModel, onOpen: (SettingsCategory) -> Unit) {
    val providers = LocalProviders.current

    DownloadFolderRow(settings, viewModel)
    SwitchRow(
        title = stringResource(R.string.settings_download_on_wi_fi_only),
        subtitle = if (settings.downloadOnWifiOnly) stringResource(R.string.settings_downloads_wait_until_there_is_wi_fi) else stringResource(R.string.settings_downloads_use_mobile_data_too),
        checked = settings.downloadOnWifiOnly,
        onCheckedChange = viewModel::setDownloadOnWifiOnly,
    )
    DownloadSourceChoice(settings, viewModel::setStreamLikeDownloadSource) { onOpen(SettingsCategory.PROVIDERS) }

    SettingsSubheader(stringResource(R.string.settings_automatic_downloads))
    SwitchRow(
        title = IMPORTED_PLAYLISTS_TITLE,
        subtitle = stringResource(R.string.settings_songs_found_online_for_a_playlist_you),
        checked = settings.resolveImportDownloadsEnabled,
        onCheckedChange = viewModel::setResolveImportDownloadsEnabled,
        feature = FeatureId.RESOLVED_DOWNLOADS,
    )
    if (providers.has(ProviderIds.YOUTUBE)) {
        val connection by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
        val autoDownload by viewModel.youtubeMusicAutoDownloadState.collectAsStateWithLifecycle()
        val haptic = LocalHapticController.current
        YouTubeMusicAutoDownloadRows(
            settings = settings,
            connection = connection,
            autoDownload = autoDownload,
            actions = YouTubeMusicDownloadActions(
                onAutoDownloadPlaylistsChange = viewModel::setYouTubeMusicAutoDownloadPlaylists,
                onAutoDownloadLikedChange = viewModel::setYouTubeMusicAutoDownloadLiked,
                onStartDownloads = {
                    haptic.quickClick()
                    viewModel.startAllYouTubeMusicDownloads()
                },
            ),
        )
    }

    SettingsAdvancedSection(stateKey = "downloads", titles = setOf("Concurrent downloads")) {
        SettingsSliderRow(
            title = stringResource(R.string.settings_concurrent_downloads),
            value = settings.maxConcurrentDownloads.toFloat(),
            valueRange = MIN_CONCURRENT_DOWNLOADS.toFloat()..MAX_CONCURRENT_DOWNLOADS.toFloat(),
            steps = MAX_CONCURRENT_DOWNLOADS - MIN_CONCURRENT_DOWNLOADS - 1,
            valueLabel = { "${it.roundToInt()} at once" },
            onValueCommit = { viewModel.setMaxConcurrentDownloads(it.roundToInt()) },
            icon = settingsIconFor(stringResource(R.string.settings_concurrent_downloads)),
        )
    }
}

@Composable
private fun DownloadFolderRow(settings: AppSettings, viewModel: SettingsViewModel) {
    val problem by viewModel.downloadFolderProblem.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshDownloadFolder()
        onPauseOrDispose {}
    }
    val haptic = LocalHapticController.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.setDownloadTreeUri(uri.toString())
    }
    val folder = settings.downloadTreeUri?.let(::readableTreeUri)
    val broken = problem.takeIf { folder != null }
    SettingsActionRow(
        title = stringResource(R.string.settings_download_folder),
        subtitle = when {
            folder == null -> stringResource(R.string.settings_no_folder_chosen)
            broken != null -> stringResource(R.string.settings_choose_it_again, folder, broken.reason)
            else -> folder
        },
        subtitleColor = if (folder == null || broken != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        actionLabel = if (folder == null) stringResource(R.string.settings_choose) else stringResource(R.string.settings_change),
        onClick = {
            haptic.quickClick()
            picker.launch(downloadFolderPickerStart(settings.downloadTreeUri))
        },
        icon = settingsIconFor(stringResource(R.string.settings_download_folder)),
    )
}

/** Picking a source that is off asks to turn it on, so both answers always lead somewhere. */
@Composable
private fun DownloadSourceChoice(settings: AppSettings, onSelect: (StreamLikeDownloadSource) -> Unit, onOpenSources: () -> Unit) {
    val providers = LocalProviders.current
    val health = LocalFeatureHealth.current
    if (!settings.soulseekEnabled && !settings.streamingEnabled) {
        SettingsActionRow(
            title = DOWNLOAD_SOURCE_TITLE,
            subtitle = stringResource(R.string.settings_nothing_to_download_from_yet_turn_on),
            actionLabel = stringResource(R.string.settings_choose),
            onClick = onOpenSources,
            icon = settingsIconFor(DOWNLOAD_SOURCE_TITLE),
        )
        return
    }
    val options = buildList {
        if (providers.has(ProviderIds.SOULSEEK)) add(StreamLikeDownloadSource.SOULSEEK)
        if (providers.has(ProviderIds.YOUTUBE)) add(StreamLikeDownloadSource.YOUTUBE_MUSIC)
    }
    if (options.size < 2) return
    val selected = settings.effectiveDownloadSource
    SettingsChoiceCard(
        title = DOWNLOAD_SOURCE_TITLE,
        subtitle = when {
            selected == StreamLikeDownloadSource.YOUTUBE_MUSIC -> stringResource(R.string.settings_quick_and_nearly_every_song_is_there)
            settings.streamingEnabled -> stringResource(R.string.settings_soulseek_first_often_lossless_youtube)
            else -> stringResource(R.string.settings_only_from_soulseek_often_lossless_not)
        },
        options = options,
        selected = selected,
        onSelect = { source ->
            val needed = if (source == StreamLikeDownloadSource.SOULSEEK) FeatureId.SOULSEEK else FeatureId.YOUTUBE
            health.turnOn(needed) { onSelect(source) }
        },
        label = { if (it == StreamLikeDownloadSource.SOULSEEK) "Best quality" else "YouTube" },
    )
}
