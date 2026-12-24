package com.tanos.inami.feature.shell.settings.songinfo

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.rememberReorderState
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.designsystem.health.FeatureLineContent
import com.tanos.inami.designsystem.health.FeatureLineText
import com.tanos.inami.feature.shell.settings.SettingsExplainer
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.WikimediaCreditsButton
import com.tanos.inami.feature.shell.settings.rememberSettingsCardSurface
import com.tanos.inami.feature.shell.settings.settingsCardSurface
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.provider.ui.LocalProviders

/** Where one kind of info comes from. */
@Composable
internal fun SourcesScreen(
    kind: CustomProviderCategory,
    onOpenPlugins: () -> Unit,
    onNavigateUp: () -> Unit,
    viewModel: SongInfoSourcesViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val labels = LocalProviders.current.metadataLabels
    val haptic = LocalHapticController.current
    var question by rememberSaveable { mutableStateOf<MetadataEnricherOption?>(null) }
    val lists = remember(settings, labels, kind) { settings?.sourceLists(kind, labels) }

    SongInfoScaffold(title = kind.title, onNavigateUp = onNavigateUp, snackbar = rememberUndoSnackbar(viewModel)) {
        val current = settings ?: return@SongInfoScaffold
        val shown = lists ?: return@SongInfoScaffold
        if (shown.isEmpty) {
            SettingsPlainItem {
                InamiEmptyState(
                    message = "No sources for ${listOf(kind).inWords()} yet",
                    hint = "Pick who Inami may ask. You can change it at any time.",
                    icon = kind.icon,
                    actionLabel = "Choose sources",
                    onAction = {
                        haptic.sectionOpen()
                        viewModel.addSources(kind)
                    },
                    compact = true,
                )
            }
        } else {
            SettingsExplainer(explain(kind, shown, current))
            if (kind == CustomProviderCategory.LYRICS && shown.used.isNotEmpty() && !current.showsOnlineLyrics) {
                FeatureLineContent(
                    text = FeatureLineText("Lyrics come from your own files only, so these aren't used yet", "Use them"),
                    modifier = Modifier.settingsCardSurface(
                        rememberSettingsCardSurface(),
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        RectangleShape,
                    ),
                ) {
                    haptic.quickClick()
                    viewModel.useOnlineLyrics()
                }
            }
            if (shown.used.isNotEmpty()) {
                SettingsSubheader(if (shown.movable > 1) "Asked in this order" else "In use")
                UsedSources(
                    lists = shown,
                    onTurnOff = { viewModel.setSource(it, false) },
                    onMove = { from, to -> viewModel.moveSource(kind, shown.used.take(shown.movable), from, to) },
                )
            }
            if (shown.off.isNotEmpty()) {
                SettingsSubheader("Off")
                shown.off.forEach { row ->
                    key(row.key) {
                        CheckRow(
                            title = row.name,
                            subtitle = row.detail,
                            checked = false,
                            onToggle = { if (row.option in ASKS_FIRST) question = row.option else viewModel.setSource(row, true) },
                        )
                    }
                }
            }
            if (shown.movable > 1) {
                SettingsSubheader("Speed")
                SwitchRow(
                    title = "Ask all at once",
                    subtitle = "The first answer wins, whatever the order. Uses more data",
                    checked = if (kind == CustomProviderCategory.COVERS) current.enricherBehavior.raceCovers else current.enricherBehavior.raceArtistImages,
                    onCheckedChange = { viewModel.setRace(kind, it) },
                    icon = Icons.Rounded.Bolt,
                )
            }
        }
        SettingsSubheader("More")
        SettingsNavigationRow(
            icon = Icons.Rounded.AddCircleOutline,
            title = "Get more sources",
            subtitle = "Every source is a small plugin",
            onClick = onOpenPlugins,
        )
        if (MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA in current.metadataEnricherOptions && kind == CustomProviderCategory.ARTIST_COVERS) {
            SettingsPlainItem { WikimediaCreditsButton() }
        }
    }

    question?.let { option ->
        val row = lists?.off?.firstOrNull { it.option == option }
        SourceQuestion(
            option = option,
            onDismiss = { question = null },
            onConfirm = {
                question = null
                row?.let { viewModel.setSource(it, true) }
            },
        )
    }
    SourcePickerSheet(viewModel.picker)
}

private val AppSettings.showsOnlineLyrics: Boolean
    get() = lyricsSource != LyricsSource.LOCAL_ONLY && lyricsSource != LyricsSource.NONE

private fun explain(kind: CustomProviderCategory, lists: SourceLists, settings: AppSettings): String {
    val count = lists.used.size
    val things = listOf(kind).inWords()
    if (count == 0) return "Off. Tick a source and Inami fills in $things."
    val raced = when (kind) {
        CustomProviderCategory.COVERS -> settings.enricherBehavior.raceCovers
        CustomProviderCategory.ARTIST_COVERS -> settings.enricherBehavior.raceArtistImages
        else -> false
    }
    val from = "${kind.title} from ${if (count == 1) "1 place" else "$count places"}"
    return when (kind) {
        CustomProviderCategory.COVERS, CustomProviderCategory.ARTIST_COVERS -> when {
            count == 1 -> "$from."
            raced -> "$from, all asked at once. The first answer wins."
            else -> "$from, tried in this order."
        }
        CustomProviderCategory.LYRICS ->
            if (count == 1) "$from." else "$from, all asked at once. The closest match wins, synced lyrics first."
        CustomProviderCategory.TAGS -> if (count == 1) "$from." else "$from. What one doesn't know, another can fill in."
        CustomProviderCategory.COMMENTS -> "$from. Inami asks when you open the comments of a song."
    }
}

@Composable
private fun UsedSources(lists: SourceLists, onTurnOff: (SourceRow) -> Unit, onMove: (Int, Int) -> Unit) {
    val reorder = rememberReorderState()
    val haptic = LocalHapticController.current
    var rowHeightPx by remember { mutableFloatStateOf(1f) }
    lists.used.forEachIndexed { index, row ->
        key(row.key) {
            val canMove = index < lists.movable
            CheckRow(
                title = row.name,
                subtitle = row.detail,
                checked = true,
                modifier = if (canMove) Modifier.reorderableRow(reorder, index).onSizeChanged { rowHeightPx = it.height.toFloat() } else Modifier,
                lifted = reorder.draggingIndex == index,
                onToggle = { onTurnOff(row) },
                trailing = {
                    if (canMove) {
                        ReorderHandle(
                            state = reorder,
                            index = index,
                            count = lists.movable,
                            rowHeightPx = rowHeightPx,
                            onMove = { from, to ->
                                haptic.quickClick()
                                onMove(from, to)
                            },
                            touchPadding = 12.dp,
                        )
                    }
                },
            )
        }
    }
}

/** Sources a person should think about for a moment before they are on. */
private val ASKS_FIRST = setOf(MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC, MetadataEnricherOption.COMMENTS_LAST_FM)

@Composable
private fun SourceQuestion(option: MetadataEnricherOption, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val haptic = LocalHapticController.current
    val youTube = option == MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (youTube) "Show comments from YouTube?" else "Show comments from Last.fm?") },
        text = {
            Text(
                if (youTube) "Inami then asks YouTube for the comments of your songs. You're responsible for following its rules where you live."
                else "Last.fm is a small service that asks apps to go easy on it. For a large library another source is the better choice.",
            )
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Keep off") }
        },
        confirmButton = {
            TextButton(onClick = { haptic.toggleSwitch(); onConfirm() }, shapes = ButtonDefaults.shapes()) { Text("Turn on") }
        },
    )
}
