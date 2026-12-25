package com.tanos.inami.feature.shell.settings.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.ScanState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.AudioIndexSummaryRow
import com.tanos.inami.feature.shell.settings.AutoPlaylistsSettings
import com.tanos.inami.feature.shell.settings.DuplicateRulesSettings
import com.tanos.inami.feature.shell.settings.LocalSettingsLinks
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SkipAwareRankingRow
import com.tanos.inami.feature.shell.settings.SoundPlaylistsSettings
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.UsuallyPlayedNowStatus
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.feature.shell.settings.songinfo.BigNumber
import com.tanos.inami.feature.shell.settings.songinfo.CardActions
import com.tanos.inami.feature.shell.settings.songinfo.PrimaryButton
import com.tanos.inami.feature.shell.settings.songinfo.StateHeader
import com.tanos.inami.feature.shell.settings.songinfo.TonalButton
import com.tanos.inami.model.AppSettings

private const val FOLDERS_TITLE = "Music folders"

@Composable
internal fun LibrarySettings(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    onOpen: (SettingsCategory) -> Unit,
    library: LibrarySettingsViewModel = hiltViewModel(),
) {
    val links = LocalSettingsLinks.current
    val folders by library.folders.collectAsStateWithLifecycle()
    val openLastFm = { onOpen(SettingsCategory.LAST_FM) }

    SettingsPlainItem { FoldersCard(folders, links.librarySources) }

    SettingsSubheader(stringResource(R.string.shell_clean_up))
    SwitchRow(
        title = stringResource(R.string.settings_remove_duplicates),
        subtitle = stringResource(R.string.settings_hides_extra_copies_nothing_is_deleted),
        checked = settings.hideDuplicatesEnabled,
        onCheckedChange = viewModel::setHideDuplicatesEnabled,
    )
    if (settings.hideDuplicatesEnabled) DuplicateRulesSettings(rules = settings.duplicateRules)
    SwitchRow(
        title = stringResource(R.string.settings_tidy_artist_list),
        subtitle = stringResource(R.string.settings_hides_broken_artists_and_ep_suffixes_in),
        checked = settings.minimalQuickFilterEnabled,
        onCheckedChange = viewModel::setMinimalQuickFilterEnabled,
    )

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
private fun FoldersCard(folders: LibraryFolders?, onOpen: () -> Unit) {
    val motion = InamiMotion.current
    val shape = MaterialTheme.shapes.extraLarge
    val scan = folders?.scan as? ScanState.Scanning
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().then(searchTargetModifier(FOLDERS_TITLE, shape, onCard = true)),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when {
                folders == null -> StateHeader(icon = null, title = stringResource(R.string.settings_counting_your_songs), detail = null)
                folders.songs == 0 && scan == null -> StateHeader(
                    icon = Icons.Rounded.LibraryMusic,
                    title = stringResource(R.string.shell_no_songs_yet),
                    detail = stringResource(R.string.settings_pick_the_folders_your_music_is_in),
                )
                else -> BigNumber(folders.songs, songsFrom(folders))
            }
            AnimatedVisibility(
                visible = scan != null,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                val share = scan?.takeIf { it.total > 0 }?.let { it.scanned.toFloat() / it.total }
                if (share == null) {
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    LinearWavyProgressIndicator(progress = { share.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
            }
            if (folders != null) {
                CardActions {
                    if (folders.songs == 0 && scan == null) PrimaryButton(stringResource(R.string.settings_add_music), onOpen) else TonalButton(FOLDERS_TITLE, onOpen)
                }
            }
        }
    }
}

private fun songsFrom(folders: LibraryFolders): String {
    val songs = if (folders.songs == 1) "song" else "songs"
    return when {
        folders.scan is ScanState.Scanning -> "$songs so far, still reading"
        folders.addedFolders == 0 -> "$songs in your library"
        folders.addedFolders == 1 -> "$songs in your library, 1 folder added by you"
        else -> "$songs in your library, ${folders.addedFolders} folders added by you"
    }
}
