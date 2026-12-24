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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.shell.settings.SettingsAdvancedSection
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.settingsCategoryIcon
import com.tanos.inami.model.AppSettings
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

    SettingsSubheader("Where it comes from")
    SongInfoDestination.entries.forEach { page ->
        val kind = page.kind ?: return@forEach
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
        title = "Get more sources",
        subtitle = if (installed == 0) "None installed yet" else "$installed installed",
        onClick = { onOpenCategory(SettingsCategory.PLUGINS) },
    )

    SettingsSubheader("Automatic")
    SwitchRow(
        title = "Enrich new songs by itself",
        subtitle = "Right after they are added to this phone",
        checked = settings.autoEnrichEnabled,
        onCheckedChange = viewModel::setAutomatic,
        feature = FeatureId.AUTO_SONG_INFO,
    )
    if (providers.supports(ProviderCapability.STREAM)) {
        SettingsRevealedRows(settings.autoEnrichEnabled) {
            SwitchRow(
                title = "Only songs from online",
                subtitle = "For new songs only: downloads and streams, not your own files",
                checked = settings.autoEnrichOnlineOnly,
                onCheckedChange = onOnlineOnlyChange,
            )
        }
        SwitchRow(
            title = "Better covers for streamed songs",
            subtitle = "Sharper artwork while you stream",
            checked = settings.improveStreamedAlbumCovers,
            onCheckedChange = onBetterCoversChange,
        )
    }
    SettingsNavigationRow(
        icon = Icons.Rounded.Schedule,
        title = "When to look things up",
        subtitle = settings.lookupLevel()?.title
            ?: "Your own mix, ${settings.enricherBehavior.contexts.size} of ${EnrichmentContext.entries.size} moments",
        onClick = { onOpen(SongInfoDestination.SCHEDULE) },
    )

    SettingsSubheader("Files")
    SettingsNavigationRow(
        icon = Icons.Rounded.SaveAs,
        title = "Write info into your music files",
        subtitle = "So other apps and players see it too",
        onClick = { onOpen(SongInfoDestination.FILES) },
    )

    SettingsAdvancedSection(stateKey = "songInfo", titles = AdvancedTitles) {
        val hasSources = remember(settings) { settings.songInfoKinds().isNotEmpty() }
        SettingsNavigationRow(
            icon = Icons.Rounded.NetworkCheck,
            title = "Test sources",
            subtitle = if (hasSources) "Check that each source answers" else "Choose a source first",
            onClick = { onOpen(SongInfoDestination.TEST_SOURCES) },
            enabled = hasSources,
        )
        SettingsNavigationRow(
            icon = Icons.Rounded.Search,
            title = "Look inside a song's info",
            subtitle = "Every field and where it came from",
            onClick = onOpenInspector,
        )
        // Typed-in sources, scraping included, belong to the GitHub build.
        if (providers.channel == DistributionChannel.FULL) {
            val own = settings.customMetadataProviders.count { it.isOwn }
            SettingsNavigationRow(
                icon = Icons.Rounded.Code,
                title = "Your own sources",
                subtitle = if (own == 0) "Connect a web address yourself" else "$own added",
                onClick = { onOpen(SongInfoDestination.OWN_SOURCES) },
            )
        }
    }

    EnrichSheet(viewModel)
    WholeLibraryQuestion(viewModel)
    SourcePickerSheet(viewModel.picker)
}

private val AdvancedTitles = setOf("Test sources", "Look inside a song's info", "Your own sources")
