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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.toggle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.feature.shell.R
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

    SettingsSubheader(stringResource(R.string.settings_look))
    LyricsLookCard(settings, viewModel::setLyricsLook, links.lyricsAppearance)
    SettingsNavigationRow(
        icon = settingsIconFor(stringResource(R.string.settings_lyrics_look)),
        title = stringResource(R.string.settings_customize_lyrics),
        subtitle = stringResource(R.string.settings_fonts_colours_spacing_and_motion),
        onClick = links.lyricsAppearance,
    )
    SwitchRow(
        title = stringResource(R.string.settings_word_by_word_lyrics),
        subtitle = stringResource(R.string.settings_words_light_up_as_theyre_sung),
        checked = settings.wordSyncedLyrics,
        onCheckedChange = viewModel::setWordSyncedLyrics,
    )

    SettingsSubheader(stringResource(R.string.settings_source))
    LyricsSourceChoice(settings.lyricsSource, viewModel::setLyricsSource)
    SettingsFeatureLine(FeatureId.ONLINE_LYRICS)
    if (settings.lyricsSource.asksOnline) {
        SettingsNavigationRow(
            icon = settingsIconFor(stringResource(R.string.settings_lyrics_sources)),
            title = stringResource(R.string.settings_lyrics_sources),
            subtitle = stringResource(R.string.settings_which_services_inami_asks_for_lyrics),
            onClick = { links.songInfo(SongInfoDestination.LYRICS) },
        )
    }

    SettingsSubheader(stringResource(R.string.shell_translation))
    SettingsNavigationRow(
        icon = settingsCategoryIcon(SettingsCategory.TRANSLATION),
        title = SettingsCategory.TRANSLATION.title,
        subtitle = when {
            settings.networking.offlineMode -> stringResource(R.string.settings_off_while_offline_mode_is_on)
            !settings.networking.translationsEnabled -> stringResource(R.string.settings_off)
            settings.autoTranslateLyrics -> stringResource(R.string.settings_translates_lyrics_by_itself)
            else -> stringResource(R.string.settings_only_when_you_ask)
        },
        onClick = { onOpen(SettingsCategory.TRANSLATION) },
    )
    SettingsFeatureLine(FeatureId.AUTO_TRANSLATE)

    SettingsSubheader(stringResource(R.string.settings_floating_lyrics))
    SwitchRow(
        title = stringResource(R.string.settings_floating_lyrics),
        subtitle = stringResource(R.string.settings_lyrics_over_other_apps),
        checked = settings.floatingLyricsEnabled,
        onCheckedChange = viewModel::setFloatingLyricsEnabled,
        feature = FeatureId.FLOATING_LYRICS,
    )
    SettingsRevealedRows(settings.floatingLyricsEnabled) {
        SettingsNavigationRow(
            icon = settingsIconFor(stringResource(R.string.settings_customize_floating_lyrics)),
            title = stringResource(R.string.settings_customize_floating_lyrics),
            subtitle = stringResource(R.string.settings_position_text_lines_and_motion),
            onClick = links.floatingLyrics,
        )
    }

    SettingsSubheader(stringResource(R.string.settings_search))
    SwitchRow(
        title = stringResource(R.string.settings_search_by_lyrics),
        subtitle = stringResource(R.string.settings_find_a_song_by_a_line_you),
        checked = settings.searchByLyricsEnabled,
        onCheckedChange = viewModel::setSearchByLyricsEnabled,
    )
    val prepared = settings.lyricsPreIndexEnabled && settings.searchByLyricsEnabled
    SwitchRow(
        title = FAST_LYRICS_SEARCH_TITLE,
        subtitle = stringResource(R.string.settings_prepares_all_lyrics_once_takes_25_mb),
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
            title = stringResource(R.string.settings_predictive_word_by_word),
            subtitle = if (settings.wordSyncedLyrics) {
                stringResource(R.string.settings_guesses_when_each_word_is_sung_if)
            } else {
                stringResource(R.string.settings_also_turns_on_word_by_word_lyrics)
            },
            checked = settings.predictiveWordLyrics && settings.wordSyncedLyrics,
            onCheckedChange = { on ->
                if (on) viewModel.setWordSyncedLyrics(true)
                viewModel.setPredictiveWordLyrics(on)
            },
        )
        LyricsTimingOffsetRow(settings.lyricsTimingOffsetMs, viewModel::setLyricsTimingOffsetMs)
        SwitchRow(
            title = stringResource(R.string.settings_match_similar_file_names),
            subtitle = stringResource(R.string.settings_uses_lrc_and_txt_files_with_a),
            checked = settings.lyricsLooseFileMatching,
            onCheckedChange = viewModel::setLyricsLooseFileMatching,
        )
        SwitchRow(
            title = stringResource(R.string.settings_clean_up_lyrics),
            subtitle = stringResource(R.string.settings_leaves_out_credits_and_section_markers),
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
        SettingsTitleRow(title = stringResource(R.string.settings_lyrics_look), subtitle = settings.lyricsLook.description)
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
            LyricsSource.PREFER_ONLINE -> stringResource(R.string.settings_synced_lyrics_from_your_files_otherwise)
            LyricsSource.PREFER_LOCAL -> stringResource(R.string.settings_your_files_first_the_internet_only_when)
            LyricsSource.LOCAL_ONLY -> stringResource(R.string.settings_only_lyrics_inside_or_next_to_your)
            LyricsSource.NONE -> stringResource(R.string.settings_no_lyrics_for_any_song)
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
        icon = settingsIconFor(stringResource(R.string.settings_lyrics_sources)),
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
        title = stringResource(R.string.settings_export_synced_lyrics),
        subtitle = when (val shown = state) {
            LyricsExportUiState.Idle -> stringResource(R.string.settings_saves_them_as_lrc_files_in_a)
            LyricsExportUiState.Exporting -> stringResource(R.string.settings_writing_the_files)
            is LyricsExportUiState.Success -> shown.message
            is LyricsExportUiState.Failed -> shown.message
        },
        subtitleColor = when (state) {
            is LyricsExportUiState.Success -> MaterialTheme.colorScheme.primary
            is LyricsExportUiState.Failed -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        actionLabel = if (exporting) stringResource(R.string.shell_cancel) else stringResource(R.string.settings_export),
        onClick = { if (exporting) viewModel.cancelLyricsExport() else picker.launch(null) },
        busy = exporting,
    )
}
