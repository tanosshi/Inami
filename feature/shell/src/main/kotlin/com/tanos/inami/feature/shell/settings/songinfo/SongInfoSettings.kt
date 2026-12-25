package com.tanos.inami.feature.shell.settings.songinfo

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsAdvancedSection
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.settingsCategoryIcon
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.EnrichmentContext
import com.tanos.inami.model.FeatureId
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

/** The Song info page: what is missing, where it comes from and when it is looked up. */
@Composable
internal fun SongInfoSettings(
    settings: AppSettings,
    onOpen: (SongInfoDestination) -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    onOpenInspector: () -> Unit,
    onOnlineOnlyChange: (Boolean) -> Unit,
    onBetterCoversChange: (Boolean) -> Unit,
    viewModel: SongInfoViewModel = hiltViewModel(),
) {
    val providers = LocalProviders.current
    val labels = providers.metadataLabels
    val card by viewModel.card.collectAsStateWithLifecycle()
    val sheet by viewModel.enrichSheet.collectAsStateWithLifecycle()
    val installed by viewModel.installedSources.collectAsStateWithLifecycle()
    SettingsPlainItem {
        SongInfoStatusCard(
            card = card,
            sheetOpen = sheet != null,
            viewModel = viewModel,
            onOpenMisses = { onOpen(SongInfoDestination.MISSES) },
            onOpenLibrary = { onOpenCategory(SettingsCategory.LIBRARY) },
        )
    }

    SettingsSubheader(stringResource(R.string.settings_where_it_comes_from))
    SongInfoDestination.entries.forEach { page ->
        val kind = page.kind ?: return@forEach
        if (kind == CustomProviderCategory.COMMENTS && !providers.supports(ProviderCapability.COMMENTS)) return@forEach
        key(kind) {
            SettingsNavigationRow(
                icon = kind.icon,
                title = kind.title,
                subtitle = remember(settings, labels, kind) { settings.sourceSummary(kind, labels) },
                onClick = { onOpen(page) },
            )
        }
    }
    SettingsNavigationRow(
        icon = settingsCategoryIcon(SettingsCategory.PLUGINS),
        title = stringResource(R.string.settings_get_more_sources),
        subtitle = if (installed == 0) stringResource(R.string.settings_none_installed_yet) else "$installed installed",
        onClick = { onOpenCategory(SettingsCategory.PLUGINS) },
    )

    SettingsSubheader(stringResource(R.string.shell_automatic))
    SwitchRow(
        title = stringResource(R.string.settings_enrich_new_songs_by_itself),
        subtitle = stringResource(R.string.settings_right_after_they_are_added_to_this),
        checked = settings.autoEnrichEnabled,
        onCheckedChange = viewModel::setAutomatic,
        feature = FeatureId.AUTO_SONG_INFO,
    )
    if (providers.supports(ProviderCapability.STREAM)) {
        SettingsRevealedRows(settings.autoEnrichEnabled) {
            SwitchRow(
                title = stringResource(R.string.settings_only_songs_from_online),
                subtitle = stringResource(R.string.settings_for_new_songs_only_downloads_and_streams),
                checked = settings.autoEnrichOnlineOnly,
                onCheckedChange = onOnlineOnlyChange,
            )
        }
        SwitchRow(
            title = stringResource(R.string.settings_better_covers_for_streamed_songs),
            subtitle = stringResource(R.string.settings_sharper_artwork_while_you_stream),
            checked = settings.improveStreamedAlbumCovers,
            onCheckedChange = onBetterCoversChange,
        )
    }
    SettingsNavigationRow(
        icon = Icons.Rounded.Schedule,
        title = stringResource(R.string.settings_when_to_look_things_up),
        subtitle = settings.lookupLevel()?.title
            ?: stringResource(R.string.settings_your_own_mix_of_moments, settings.enricherBehavior.contexts.size, EnrichmentContext.entries.size),
        onClick = { onOpen(SongInfoDestination.SCHEDULE) },
    )

    SettingsSubheader(stringResource(R.string.settings_files))
    SettingsNavigationRow(
        icon = Icons.Rounded.SaveAs,
        title = stringResource(R.string.settings_write_info_into_your_music_files),
        subtitle = stringResource(R.string.settings_so_other_apps_and_players_see_it),
        onClick = { onOpen(SongInfoDestination.FILES) },
    )

    SettingsAdvancedSection(stateKey = "songInfo", titles = AdvancedTitles) {
        val hasSources = remember(settings) { settings.songInfoKinds().isNotEmpty() }
        SettingsNavigationRow(
            icon = Icons.Rounded.NetworkCheck,
            title = stringResource(R.string.settings_test_sources),
            subtitle = if (hasSources) stringResource(R.string.settings_check_that_each_source_answers) else stringResource(R.string.settings_choose_a_source_first),
            onClick = { onOpen(SongInfoDestination.TEST_SOURCES) },
            enabled = hasSources,
        )
        SettingsNavigationRow(
            icon = Icons.Rounded.Search,
            title = stringResource(R.string.settings_look_inside_a_songs_info),
            subtitle = stringResource(R.string.settings_every_field_and_where_it_came_from),
            onClick = onOpenInspector,
        )
        // Typed-in sources, scraping included, belong to the GitHub build.
        if (providers.channel == DistributionChannel.FULL) {
            val own = settings.customMetadataProviders.count { it.isOwn }
            SettingsNavigationRow(
                icon = Icons.Rounded.Code,
                title = stringResource(R.string.settings_your_own_sources),
                subtitle = if (own == 0) stringResource(R.string.settings_connect_a_web_address_yourself) else "$own added",
                onClick = { onOpen(SongInfoDestination.OWN_SOURCES) },
            )
        }
    }

    EnrichSheet(viewModel)
    WholeLibraryQuestion(viewModel)
    SourcePickerSheet(viewModel.picker)
}

private val AdvancedTitles = setOf("Test sources", "Look inside a song's info", "Your own sources")
