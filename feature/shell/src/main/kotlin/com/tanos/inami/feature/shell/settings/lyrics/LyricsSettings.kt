package com.tanos.inami.feature.shell.settings.lyrics

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.toggle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.feature.shell.settings.LocalSettingsLinks
import com.tanos.inami.feature.shell.settings.LyricsExportUiState
import com.tanos.inami.feature.shell.settings.LyricsLivePreview
import com.tanos.inami.feature.shell.settings.SettingsActionRow
import com.tanos.inami.feature.shell.settings.SettingsAdvancedSection
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsChoiceCard
import com.tanos.inami.feature.shell.settings.SettingsFeatureLine
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsTitleRow
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.settingsCategoryIcon
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.feature.shell.settings.songinfo.SongInfoDestination
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.playerLyricsFontScale

internal const val LYRICS_SOURCE_TITLE = "Where lyrics come from"
internal const val FAST_LYRICS_SEARCH_TITLE = "Make lyrics search faster"

@Composable
internal fun LyricsSettings(settings: AppSettings, viewModel: SettingsViewModel, onOpen: (SettingsCategory) -> Unit) {
    val links = LocalSettingsLinks.current

    SettingsSubheader("Look")
    LyricsLookCard(settings, viewModel::setLyricsLook, links.lyricsAppearance)
    SettingsNavigationRow(
        icon = settingsIconFor("Lyrics look"),
        title = "Customize lyrics",
        subtitle = "Fonts, colours, spacing and motion",
        onClick = links.lyricsAppearance,
    )
    SwitchRow(
        title = "Word-by-word lyrics",
        subtitle = "Words light up as they're sung",
        checked = settings.wordSyncedLyrics,
        onCheckedChange = viewModel::setWordSyncedLyrics,
    )

    SettingsSubheader("Source")
    LyricsSourceChoice(settings.lyricsSource, viewModel::setLyricsSource)
    SettingsFeatureLine(FeatureId.ONLINE_LYRICS)
    if (settings.lyricsSource.asksOnline) {
        SettingsNavigationRow(
            icon = settingsIconFor("Lyrics sources"),
            title = "Lyrics sources",
            subtitle = "Which services Inami asks for lyrics",
            onClick = { links.songInfo(SongInfoDestination.LYRICS) },
        )
    }

    SettingsSubheader("Translation")
    SettingsNavigationRow(
        icon = settingsCategoryIcon(SettingsCategory.TRANSLATION),
        title = SettingsCategory.TRANSLATION.title,
        subtitle = when {
            settings.networking.offlineMode -> "Off while offline mode is on"
            !settings.networking.translationsEnabled -> "Off"
            settings.autoTranslateLyrics -> "Translates lyrics by itself"
            else -> "Only when you ask"
        },
        onClick = { onOpen(SettingsCategory.TRANSLATION) },
    )
    SettingsFeatureLine(FeatureId.AUTO_TRANSLATE)

    SettingsSubheader("Floating lyrics")
    SwitchRow(
        title = "Floating lyrics",
        subtitle = "Lyrics over other apps",
        checked = settings.floatingLyricsEnabled,
        onCheckedChange = viewModel::setFloatingLyricsEnabled,
        feature = FeatureId.FLOATING_LYRICS,
    )
    SettingsRevealedRows(settings.floatingLyricsEnabled) {
        SettingsNavigationRow(
            icon = settingsIconFor("Customize floating lyrics"),
            title = "Customize floating lyrics",
            subtitle = "Position, text, lines and motion",
            onClick = links.floatingLyrics,
        )
    }

    SettingsSubheader("Search")
    SwitchRow(
        title = "Search by lyrics",
        subtitle = "Find a song by a line you remember",
        checked = settings.searchByLyricsEnabled,
        onCheckedChange = viewModel::setSearchByLyricsEnabled,
    )
    val prepared = settings.lyricsPreIndexEnabled && settings.searchByLyricsEnabled
    SwitchRow(
        title = FAST_LYRICS_SEARCH_TITLE,
        subtitle = "Prepares all lyrics once. Takes 25 MB per 1,000 songs.",
        checked = prepared,
        onCheckedChange = viewModel::setFastLyricsSearch,
    )
    SettingsRevealedRows(prepared) {
        val state by viewModel.lyricsIndexState.collectAsStateWithLifecycle()
        LyricsSearchProgress(
            state = state,
            onStart = viewModel::startIndexing,
            onPause = viewModel::pauseIndexing,
            onResume = viewModel::resumeIndexing,
        )
    }

    SettingsAdvancedSection(
        stateKey = "lyrics",
        titles = setOf(
            "Predictive word-by-word",
            "Timing offset",
            "Match similar file names",
            "Clean up lyrics",
            "Export synced lyrics",
        ),
    ) {
        SwitchRow(
            title = "Predictive word-by-word",
            subtitle = if (settings.wordSyncedLyrics) {
                "Guesses when each word is sung if the lyrics only know the line"
            } else {
                "Also turns on Word-by-word lyrics"
            },
            checked = settings.predictiveWordLyrics && settings.wordSyncedLyrics,
            onCheckedChange = { on ->
                if (on) viewModel.setWordSyncedLyrics(true)
                viewModel.setPredictiveWordLyrics(on)
            },
        )
        LyricsTimingOffsetRow(settings.lyricsTimingOffsetMs, viewModel::setLyricsTimingOffsetMs)
        SwitchRow(
            title = "Match similar file names",
            subtitle = "Uses .lrc and .txt files with a name close to the song's",
            checked = settings.lyricsLooseFileMatching,
            onCheckedChange = viewModel::setLyricsLooseFileMatching,
        )
        SwitchRow(
            title = "Clean up lyrics",
            subtitle = "Leaves out credits and section markers",
            checked = settings.processLyrics,
            onCheckedChange = viewModel::setProcessLyrics,
        )
        LyricsExportRow(viewModel)
    }
}

private val LyricsSource.asksOnline: Boolean get() = this == LyricsSource.PREFER_LOCAL || this == LyricsSource.PREFER_ONLINE

@Composable
private fun LyricsLookCard(settings: AppSettings, onSelect: (LyricsLook) -> Unit, onOpen: () -> Unit) {
    val haptic = LocalHapticController.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(title = "Lyrics look", subtitle = settings.lyricsLook.description)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LyricsLook.entries.forEach { look ->
                FilterChip(
                    selected = settings.lyricsLook == look,
                    onClick = {
                        if (settings.lyricsLook != look) {
                            haptic.quickClick()
                            onSelect(look)
                        }
                    },
                    label = { Text(look.label) },
                    shape = MaterialTheme.shapes.extraLargeIncreased,
                )
            }
        }
        LyricsLivePreview(
            look = settings.lyricsLook,
            style = settings.lyricsStyle,
            fontScale = playerLyricsFontScale(settings.playerLyricsFontScalePercent),
            modifier = Modifier.fillMaxWidth().height(220.dp).clip(MaterialTheme.shapes.medium),
            onClick = {
                haptic.quickClick()
                onOpen()
            },
        )
    }
}

@Composable
private fun LyricsSourceChoice(selected: LyricsSource, onSelect: (LyricsSource) -> Unit) {
    val health = LocalFeatureHealth.current
    SettingsChoiceCard(
        title = LYRICS_SOURCE_TITLE,
        subtitle = when (selected) {
            LyricsSource.PREFER_ONLINE -> "Synced lyrics from your files, otherwise from the internet"
            LyricsSource.PREFER_LOCAL -> "Your files first. The internet only when a song has no lyrics."
            LyricsSource.LOCAL_ONLY -> "Only lyrics inside or next to your music files"
            LyricsSource.NONE -> "No lyrics for any song"
        },
        options = listOf(LyricsSource.PREFER_ONLINE, LyricsSource.PREFER_LOCAL, LyricsSource.LOCAL_ONLY, LyricsSource.NONE),
        selected = selected,
        onSelect = { source -> health.toggle(FeatureId.ONLINE_LYRICS, source.asksOnline) { onSelect(source) } },
        label = { source ->
            when (source) {
                LyricsSource.PREFER_ONLINE -> "Online first"
                LyricsSource.PREFER_LOCAL -> "My files first"
                LyricsSource.LOCAL_ONLY -> "Only my files"
                LyricsSource.NONE -> "Off"
            }
        },
        icon = settingsIconFor("Lyrics sources"),
        maxPerLine = 2,
    )
}

@Composable
private fun LyricsExportRow(viewModel: SettingsViewModel) {
    val state by viewModel.lyricsExportState.collectAsStateWithLifecycle()
    val resolver = LocalContext.current.contentResolver
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        viewModel.exportSyncedLyrics(uri.toString())
    }
    val exporting = state is LyricsExportUiState.Exporting
    SettingsActionRow(
        title = "Export synced lyrics",
        subtitle = when (val shown = state) {
            LyricsExportUiState.Idle -> "Saves them as .lrc files in a folder you pick"
            LyricsExportUiState.Exporting -> "Writing the files"
            is LyricsExportUiState.Success -> shown.message
            is LyricsExportUiState.Failed -> shown.message
        },
        subtitleColor = when (state) {
            is LyricsExportUiState.Success -> MaterialTheme.colorScheme.primary
            is LyricsExportUiState.Failed -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        actionLabel = if (exporting) "Cancel" else "Export",
        onClick = { if (exporting) viewModel.cancelLyricsExport() else picker.launch(null) },
        busy = exporting,
    )
}
