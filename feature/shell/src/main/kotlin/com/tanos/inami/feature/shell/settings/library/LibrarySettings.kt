package com.tanos.inami.feature.shell.settings.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.rememberAudioAccess
import com.tanos.inami.feature.shell.settings.AudioIndexSummaryRow
import com.tanos.inami.feature.shell.settings.AutoPlaylistsSettings
import com.tanos.inami.feature.shell.settings.DuplicateRulesSettings
import com.tanos.inami.feature.shell.settings.LocalSettingsLinks
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SkipAwareRankingRow
import com.tanos.inami.feature.shell.settings.SoundPlaylistsSettings
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.UsuallyPlayedNowStatus
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.model.AppSettings

@Composable
internal fun LibrarySettings(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    onOpen: (SettingsCategory) -> Unit,
    library: LibrarySettingsViewModel = hiltViewModel(),
) {
    val links = LocalSettingsLinks.current
    val openLastFm = { onOpen(SettingsCategory.LAST_FM) }

    SettingsPlainItem {
        val overview by library.overview.collectAsStateWithLifecycle()
        LibraryHero(overview, rememberAudioAccess(library::onAccessAllowed), library::scanNow, links.librarySources)
    }

    SettingsSubheader(stringResource(R.string.shell_clean_up))
    SettingsPlainItem { CleanUp(library, duplicatesHidden = settings.hideDuplicatesEnabled, onOpenBin = links.recyclingBin) }

    SettingsSubheader(stringResource(R.string.library_artists_and_duplicates))
    SwitchRow(
        title = stringResource(R.string.settings_tidy_artist_list),
        subtitle = stringResource(R.string.settings_hides_broken_artists_and_ep_suffixes_in),
        checked = settings.minimalQuickFilterEnabled,
        onCheckedChange = viewModel::setMinimalQuickFilterEnabled,
    )
    SwitchRow(
        title = stringResource(R.string.settings_remove_duplicates),
        subtitle = stringResource(R.string.settings_hides_extra_copies_nothing_is_deleted),
        checked = settings.hideDuplicatesEnabled,
        onCheckedChange = viewModel::setHideDuplicatesEnabled,
    )
    SettingsRevealedRows(settings.hideDuplicatesEnabled) {
        DuplicateRulesSettings(rules = settings.duplicateRules, onChange = viewModel::setDuplicateRules)
    }

    SettingsSubheader(stringResource(R.string.settings_automatic_playlists))
    AutoPlaylistsSettings(onOpenLastFm = openLastFm)
    SoundPlaylistsSettings()
    AudioIndexSummaryRow(onOpen = links.audioIndex)

    SettingsSubheader(stringResource(R.string.settings_listening_habits))
    UsuallyPlayedNowStatus(onOpenLastFm = openLastFm)
    SkipAwareRankingRow()

    SettingsSubheader(stringResource(R.string.settings_look_closer))
    SettingsNavigationRow(
        icon = settingsIconFor(stringResource(R.string.settings_music_insight)),
        title = stringResource(R.string.settings_music_insight),
        subtitle = stringResource(R.string.settings_listening_time_top_songs_streaks_and),
        onClick = links.musicInsight,
    )
    SettingsNavigationRow(
        icon = Icons.Filled.Speed,
        title = stringResource(R.string.settings_predict_song_bpm),
        subtitle = stringResource(R.string.settings_estimate_the_tempo_of_your_songs),
        onClick = links.bpmPredictor,
    )
}

@Composable
private fun CleanUp(library: LibrarySettingsViewModel, duplicatesHidden: Boolean, onOpenBin: () -> Unit) {
    val cleanup by library.cleanup.collectAsStateWithLifecycle()
    val check by library.duplicateCheck.collectAsStateWithLifecycle()
    val emptying by library.emptyingBin.collectAsStateWithLifecycle()
    var showingMissing by rememberSaveable { mutableStateOf(false) }
    LibraryCleanupSection(
        cleanup = cleanup,
        duplicatesHidden = duplicatesHidden,
        check = check,
        emptyingBin = emptying,
        onCheckDuplicates = library::checkDuplicates,
        onShowMissing = { showingMissing = true },
        onOpenBin = onOpenBin,
        onEmptyBin = library::emptyBin,
    )
    val counted = cleanup
    if (showingMissing && counted != null) {
        val songs by library.missing.collectAsStateWithLifecycle()
        val recoveries by library.recoveries.collectAsStateWithLifecycle()
        MissingSongsSheet(
            total = counted.missing,
            songs = songs,
            recoveries = recoveries,
            onScan = library::scanNow,
            onFindAgain = library::findAgain,
            onRemoveAll = library::removeMissing,
            onDismiss = { showingMissing = false },
        )
    }
}
