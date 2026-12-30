package com.tanos.inami.feature.shell.settings.equalizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import com.tanos.inami.designsystem.component.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiRowIcon
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.MorphingPlayPauseIcon
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.rememberSliderDetentHaptics
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.ListeningLabSize
import com.tanos.inami.model.Song
import com.tanos.inami.model.SpectrumPosition
import java.util.Locale

/** Play a song and hear what the equalizer does to it. */
@Composable
internal fun ListeningLabSection(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    var picking by rememberSaveable { mutableStateOf(false) }
    RevealColumn(Modifier.fillMaxWidth(), spacing = 12.dp) {
        LabPlayer(state, viewModel)
        if (state.settings.listeningLabSize != ListeningLabSize.COLLAPSED) {
            if (state.temporarySongActive) BorrowedSong(viewModel)
            CompareGroup(state.listeningComparison, viewModel::selectComparison)
            LabSwitches(state, viewModel)
            val haptic = LocalHapticController.current
            TextButton(onClick = { haptic.quickClick(); picking = true }, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(ButtonDefaults.IconSize))
                Text(stringResource(if (state.playback.currentSong == null) R.string.settings_choose_song else R.string.eq_try_another_song))
            }
        }
    }
    if (picking) {
        SongPickerSheet(
            songs = state.librarySongs,
            onDismiss = { picking = false },
            onSong = { song ->
                viewModel.chooseListeningSong(song)
                picking = false
            },
        )
    }
}

@Composable
private fun LabPlayer(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val playback = state.playback
    val song = playback.currentSong
    val collapsed = state.settings.listeningLabSize == ListeningLabSize.COLLAPSED
    Surface(
        shape = cardShape(32.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ArtworkImage(
                    model = song?.artworkUri,
                    contentDescription = null,
                    shape = if (playback.isPlaying) MaterialShapes.Cookie9Sided.toShape() else InamiArtworkShapes.tile,
                    requestSizePx = 192,
                    modifier = Modifier.size(56.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        song?.title ?: stringResource(R.string.settings_listening_lab),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (song == null) {
                            stringResource(R.string.settings_no_song_selected)
                        } else {
                            song.artist.ifBlank { stringResource(R.string.settings_unknown_artist) }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val playLabel = stringResource(if (playback.isPlaying) R.string.eq_pause else R.string.eq_play)
                FilledIconToggleButton(
                    checked = playback.isPlaying,
                    enabled = song != null,
                    onCheckedChange = {
                        haptic.raindropSplashClean()
                        viewModel.playPause()
                    },
                    shapes = IconButtonDefaults.toggleableShapes(),
                    colors = IconButtonDefaults.filledIconToggleButtonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                    modifier = Modifier.semantics { contentDescription = playLabel },
                ) { MorphingPlayPauseIcon(isPlaying = playback.isPlaying, modifier = Modifier.size(24.dp)) }
                FoldButton(collapsed, viewModel::setListeningLabSize)
            }
            if (!collapsed && song != null && playback.durationMs > 0L) {
                Seeker(playback.positionMs, playback.durationMs, viewModel::seekTo)
            }
        }
    }
}

@Composable
private fun FoldButton(collapsed: Boolean, onSize: (ListeningLabSize) -> Unit) {
    val haptic = LocalHapticController.current
    val label = stringResource(if (collapsed) R.string.settings_expand_listening_lab else R.string.settings_collapse_listening_lab)
    InamiTooltip(label) {
        IconButton(
            onClick = {
                haptic.quickClick()
                onSize(if (collapsed) ListeningLabSize.EXPANDED else ListeningLabSize.COLLAPSED)
            },
            modifier = Modifier.semantics { stateDescription = if (collapsed) "Collapsed" else "Expanded" },
            shapes = IconButtonDefaults.shapes(),
        ) { Icon(if (collapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess, contentDescription = label) }
    }
}

/** Seeks once, on release: seeking on every step of a drag makes the sound stutter. */
@Composable
private fun Seeker(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val range = 0f..durationMs.toFloat()
    val ticks = rememberSliderDetentHaptics(range)
    var dragged by remember(durationMs) { mutableStateOf<Float?>(null) }
    val shown = dragged ?: positionMs.toFloat()
    Slider(
        value = shown.coerceIn(range),
        onValueChange = {
            ticks(it)
            dragged = it
        },
        onValueChangeFinished = {
            dragged?.let { onSeek(it.toLong()) }
            dragged = null
        },
        valueRange = range,
        colors = SliderDefaults.colors(
            thumbColor = colors.onPrimaryContainer,
            activeTrackColor = colors.onPrimaryContainer,
            inactiveTrackColor = colors.onPrimaryContainer.copy(alpha = 0.24f),
        ),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val style = MaterialTheme.typography.labelLarge.tabularFigures()
        Text(shown.toLong().duration(), style = style)
        Text(durationMs.duration(), style = style)
    }
}

@Composable
private fun BorrowedSong(viewModel: EqualizerViewModel) {
    val haptic = LocalHapticController.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { haptic.quickClick(); viewModel.returnToPreviousSong() }, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(R.string.settings_return_to_previous))
        }
        TextButton(onClick = { haptic.quickClick(); viewModel.keepListeningSong() }, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(R.string.settings_keep_this_song))
        }
    }
}

@Composable
private fun CompareGroup(selected: ListeningComparison, onSelect: (ListeningComparison) -> Unit) {
    val noEq = stringResource(R.string.eq_no_eq)
    val now = stringResource(R.string.eq_now)
    val saved = stringResource(R.string.settings_saved)
    Column {
        SegmentedListHeader(stringResource(R.string.eq_listen_to))
        InamiConnectedChoiceGroup(
            options = listOf(ListeningComparison.ORIGINAL, ListeningComparison.A, ListeningComparison.B),
            selected = selected,
            onSelect = onSelect,
            label = {
                when (it) {
                    ListeningComparison.ORIGINAL -> noEq
                    ListeningComparison.A -> now
                    ListeningComparison.B -> saved
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LabSwitches(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    val settings = state.settings
    val durationMs = state.playback.durationMs
    val canLoop = durationMs > MIN_LOOP_MS
    val before = stringResource(R.string.eq_before)
    val after = stringResource(R.string.eq_after)
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        LabSwitch(0, Icons.AutoMirrored.Rounded.VolumeUp, stringResource(R.string.eq_same_loudness), stringResource(R.string.eq_so_louder_doesnt_sound_better), settings.levelMatchEnabled, viewModel::setLevelMatchEnabled)
        LabSwitch(
            index = 1,
            icon = Icons.Rounded.Repeat,
            title = stringResource(R.string.eq_loop_a_part),
            detail = when {
                !canLoop -> stringResource(R.string.eq_play_a_song_first)
                state.loopEnabled -> stringResource(R.string.eq_from_to, state.loopStartMs.duration(), state.loopEndMs.duration())
                else -> stringResource(R.string.eq_repeats_fifteen_seconds)
            },
            checked = state.loopEnabled,
            onChange = viewModel::setLoopEnabled,
            enabled = canLoop || state.loopEnabled,
        ) {
            if (state.loopEnabled && canLoop) {
                val range = 0f..durationMs.toFloat()
                val startTicks = rememberSliderDetentHaptics(range)
                val endTicks = rememberSliderDetentHaptics(range)
                RangeSlider(
                    value = state.loopStartMs.toFloat().coerceIn(range)..state.loopEndMs.toFloat().coerceIn(range),
                    onValueChange = {
                        startTicks(it.start)
                        endTicks(it.endInclusive)
                        viewModel.setLoopRange(it.start.toLong(), it.endInclusive.toLong())
                    },
                    valueRange = range,
                )
            }
        }
        LabSwitch(
            index = 2,
            icon = Icons.Rounded.GraphicEq,
            title = stringResource(R.string.settings_live_spectrum),
            detail = stringResource(if (settings.analyzerPosition == SpectrumPosition.PRE_EQ) R.string.eq_before_the_equalizer else R.string.eq_after_the_equalizer),
            checked = settings.analyzerEnabled,
            onChange = viewModel::setAnalyzerEnabled,
        ) {
            if (settings.analyzerEnabled) {
                InamiConnectedChoiceGroup(
                    options = SpectrumPosition.entries,
                    selected = settings.analyzerPosition,
                    onSelect = viewModel::setSpectrumPosition,
                    label = { if (it == SpectrumPosition.PRE_EQ) before else after },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    val meters = state.meters
    Text(
        stringResource(R.string.settings_input_dbfs_output_dbfs_limiter_db_match, meters.inputPeak.amplitudeDb(), meters.outputPeak.amplitudeDb(), meters.limiterGainReductionDb.db(), meters.comparisonGainDb.db()),
        style = MaterialTheme.typography.bodySmall.tabularFigures(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Only the top line switches, so the controls under it can be dragged and tapped on their own. */
@Composable
private fun LabSwitch(
    index: Int,
    icon: ImageVector,
    title: String,
    detail: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    extra: @Composable () -> Unit = {},
) {
    val haptic = LocalHapticController.current
    SegmentedListItem(index = index, count = LAB_SWITCHES, enabled = enabled) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch) {
                    haptic.toggleSwitch()
                    onChange(it)
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                InamiRowIcon(icon)
                InamiRowText(title, detail)
                InamiSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
            }
            extra()
        }
    }
}

@Composable
private fun SongPickerSheet(
    songs: List<Song>,
    onDismiss: () -> Unit,
    onSong: (Song) -> Unit,
) {
    val haptic = LocalHapticController.current
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(songs, query) {
        songs.asSequence()
            .filter { query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true) }
            .take(100)
            .toList()
    }
    InamiSheet(title = stringResource(R.string.settings_choose_listening_song), onDismiss = onDismiss, scrollable = false) {
        InamiSearchField(query, { query = it }, stringResource(R.string.settings_search_library))
        if (matches.isEmpty()) {
            InamiEmptyState(message = stringResource(R.string.settings_no_matching_songs), icon = Icons.Outlined.SearchOff, compact = true)
        } else {
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                itemsIndexed(matches, key = { _, song -> song.id }) { index, song ->
                    SegmentedListItem(
                        index = index,
                        count = matches.size,
                        onClick = { haptic.quickClick(); onSong(song) },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        ArtworkImage(song.artworkUri, contentDescription = null, modifier = Modifier.size(48.dp))
                        InamiRowText(song.title, song.artist)
                    }
                }
            }
        }
    }
}

private fun Long.duration(): String {
    val totalSeconds = (this / 1_000L).coerceAtLeast(0L)
    return "%d:%02d".format(Locale.US, totalSeconds / 60L, totalSeconds % 60L)
}

private fun Float.amplitudeDb(): String {
    val db = if (this <= 0f) -90.0 else 20.0 * kotlin.math.log10(toDouble())
    return String.format(Locale.US, "%.1f", db.coerceAtLeast(-90.0))
}

private fun Float.db(): String = String.format(Locale.US, "%.1f", this)

private const val LAB_SWITCHES = 3
private const val MIN_LOOP_MS = 1_000L
