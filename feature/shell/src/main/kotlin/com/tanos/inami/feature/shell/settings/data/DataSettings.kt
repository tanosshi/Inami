package com.tanos.inami.feature.shell.settings.data

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Update
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsActionRow
import com.tanos.inami.feature.shell.settings.SettingsChoiceCard
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.model.SaverTopic
import com.tanos.inami.network.http.NetworkState
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders

internal const val DATA_SAVER_TITLE = "Data saver"

@Composable
internal fun DataSettings(settings: AppSettings, viewModel: SettingsViewModel, data: DataViewModel = hiltViewModel()) {
    val network by data.network.collectAsStateWithLifecycle()
    val androidDataSaver by data.androidDataSaver.collectAsStateWithLifecycle()
    val providers = LocalProviders.current
    val options = remember(providers, settings.soulseekStreamingEnabled) {
        DataOptions(
            streams = providers.supports(ProviderCapability.STREAM),
            youTube = providers.has(ProviderIds.YOUTUBE),
            soulseek = settings.soulseekStreamingEnabled,
            comments = providers.supports(ProviderCapability.COMMENTS),
            updates = providers.channel == DistributionChannel.FULL,
        )
    }
    DataPage(
        settings = settings,
        network = network,
        androidDataSaver = androidDataSaver,
        options = options,
        onChange = viewModel::updateNetworking,
        onMissingAlbumSongs = viewModel::setFindMissingAlbumSongs,
    )
}

@Composable
internal fun DataPage(
    settings: AppSettings,
    network: NetworkState,
    androidDataSaver: Boolean,
    options: DataOptions,
    onChange: (NetworkingSettings.() -> NetworkingSettings) -> Unit,
    onMissingAlbumSongs: (Boolean) -> Unit,
) {
    val networking = settings.networking
    SettingsPlainItem {
        DataHero(
            status = dataStatus(networking, network, options),
            offline = networking.offlineMode,
            onOfflineChange = { on -> onChange { copy(offlineMode = on) } },
        )
    }

    SwitchRow(
        title = DATA_SAVER_TITLE,
        subtitle = stringResource(R.string.data_saver_what),
        checked = networking.dataSaver,
        onCheckedChange = { on -> onChange { copy(dataSaver = on) } },
        icon = Icons.Rounded.DataSaverOn,
    )
    SettingsRevealedRows(networking.dataSaver) { SaverChoices(networking, options, onChange) }
    if (androidDataSaver) AndroidDataSaverRow()

    if (options.streams) {
        SettingsChoiceCard(
            title = stringResource(R.string.data_quality),
            subtitle = stringResource(
                when {
                    networking.smallStreams -> R.string.data_quality_small_help
                    networking.playsSmallStreams -> R.string.data_quality_waits_for_saver
                    else -> R.string.data_quality_best_help
                },
            ),
            options = listOf(false, true),
            selected = networking.smallStreams,
            onSelect = { small -> onChange { copy(smallStreams = small) } },
            label = { small -> if (small) "Smaller" else "Best" },
        )
    }

    if (options.streams || options.comments) LoadsByItself(settings, options, onChange, onMissingAlbumSongs)
}

@Composable
private fun SaverChoices(
    networking: NetworkingSettings,
    options: DataOptions,
    onChange: (NetworkingSettings.() -> NetworkingSettings) -> Unit,
) {
    SettingsChoiceCard(
        title = stringResource(R.string.data_saver_when),
        subtitle = stringResource(if (networking.saver.always) R.string.data_saver_always_help else R.string.data_saver_mobile_help),
        options = listOf(false, true),
        selected = networking.saver.always,
        onSelect = { always -> onChange { copy(saver = saver.copy(always = always)) } },
        label = { always -> if (always) "Always" else "On mobile data" },
    )
    SettingsSubheader(stringResource(R.string.data_saver_holds_back))
    options.topics.forEach { topic ->
        SwitchRow(
            title = topic.title(),
            subtitle = topic.effect(options),
            checked = networking.saver.holds(topic),
            onCheckedChange = { held -> onChange { copy(saver = saver.with(topic, held)) } },
            icon = topic.icon,
        )
    }
}

/** What Android itself holds back, which no switch in Inami can change. */
@Composable
private fun AndroidDataSaverRow() {
    val context = LocalContext.current
    SettingsActionRow(
        title = stringResource(R.string.data_android_saver),
        subtitle = stringResource(R.string.data_android_saver_help),
        actionLabel = stringResource(R.string.data_android_saver_allow),
        onClick = { context.openBackgroundDataSettings() },
        icon = Icons.Rounded.DataSaverOn,
    )
}

@Composable
private fun LoadsByItself(
    settings: AppSettings,
    options: DataOptions,
    onChange: (NetworkingSettings.() -> NetworkingSettings) -> Unit,
    onMissingAlbumSongs: (Boolean) -> Unit,
) {
    val networking = settings.networking
    val waits = stringResource(R.string.data_waits_for_saver)

    @Composable
    fun explained(topic: SaverTopic, on: Boolean, text: Int) =
        if (on && networking.holdsBack(topic)) waits else stringResource(text)

    SettingsSubheader(stringResource(R.string.settings_what_inami_loads_by_itself))
    if (options.streams) {
        SwitchRow(
            title = stringResource(R.string.settings_preload_upcoming_online_songs),
            subtitle = explained(
                SaverTopic.PRELOADING,
                networking.onlineSongPreloadingEnabled,
                R.string.settings_the_next_song_starts_without_a_wait,
            ),
            checked = networking.onlineSongPreloadingEnabled,
            onCheckedChange = { on -> onChange { copy(onlineSongPreloadingEnabled = on) } },
        )
        SwitchRow(
            title = stringResource(R.string.settings_show_missing_album_songs),
            subtitle = explained(
                SaverTopic.LOOKUPS,
                settings.findMissingAlbumSongs,
                R.string.settings_checks_albums_for_songs_you_dont_have,
            ),
            checked = settings.findMissingAlbumSongs,
            onCheckedChange = onMissingAlbumSongs,
        )
    }
    if (options.comments) {
        SwitchRow(
            title = stringResource(R.string.settings_automatic_comment_fetching),
            subtitle = explained(
                SaverTopic.COMMENTS,
                networking.automaticCommentFetchEnabled,
                R.string.settings_comments_are_there_as_soon_as_an,
            ),
            checked = networking.automaticCommentFetchEnabled,
            onCheckedChange = { on -> onChange { copy(automaticCommentFetchEnabled = on) } },
        )
        SwitchRow(
            title = stringResource(R.string.settings_comment_profile_pictures),
            subtitle = explained(
                SaverTopic.COMMENTS,
                networking.commentProfilePicturesEnabled,
                if (networking.commentProfilePicturesEnabled) {
                    R.string.settings_pictures_next_to_comments
                } else {
                    R.string.settings_initials_instead_of_pictures
                },
            ),
            checked = networking.commentProfilePicturesEnabled,
            onCheckedChange = { on -> onChange { copy(commentProfilePicturesEnabled = on) } },
        )
    }
}

@Composable
private fun SaverTopic.title(): String = stringResource(
    when (this) {
        SaverTopic.COVERS -> R.string.data_covers
        SaverTopic.STREAMS -> R.string.data_streams
        SaverTopic.PRELOADING -> R.string.data_preloading
        SaverTopic.COMMENTS -> R.string.data_comments
        SaverTopic.LOOKUPS -> R.string.data_lookups
        SaverTopic.SYNC -> R.string.data_sync
        SaverTopic.UPDATES -> R.string.data_updates
    },
)

@Composable
private fun SaverTopic.effect(options: DataOptions): String = when (this) {
    SaverTopic.COVERS -> stringResource(R.string.data_covers_effect)
    SaverTopic.STREAMS -> listOfNotNull(
        stringResource(R.string.data_streams_effect),
        if (options.youTube) stringResource(R.string.data_streams_youtube) else null,
        if (options.soulseek) stringResource(R.string.data_streams_soulseek) else null,
    ).joinToString(" ")
    SaverTopic.PRELOADING -> stringResource(R.string.data_preloading_effect)
    SaverTopic.COMMENTS -> stringResource(R.string.data_comments_effect)
    SaverTopic.LOOKUPS -> stringResource(R.string.data_lookups_effect)
    SaverTopic.SYNC -> stringResource(R.string.data_sync_effect)
    SaverTopic.UPDATES -> stringResource(R.string.data_updates_effect)
}

private val SaverTopic.icon: ImageVector
    get() = when (this) {
        SaverTopic.COVERS -> Icons.Rounded.Image
        SaverTopic.STREAMS -> Icons.Rounded.Speed
        SaverTopic.PRELOADING -> Icons.Rounded.FastForward
        SaverTopic.COMMENTS -> Icons.AutoMirrored.Rounded.Comment
        SaverTopic.LOOKUPS -> Icons.Rounded.LibraryMusic
        SaverTopic.SYNC -> Icons.Rounded.Sync
        SaverTopic.UPDATES -> Icons.Rounded.Update
    }

/** Some phones leave the page for one app out; the app's own page leads there as well. */
private fun Context.openBackgroundDataSettings() {
    val app = "package:$packageName".toUri()
    runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS, app)) }
        .recoverCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)) }
}
