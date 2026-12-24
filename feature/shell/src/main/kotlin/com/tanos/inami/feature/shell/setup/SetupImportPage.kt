package com.tanos.inami.feature.shell.setup

import com.tanos.inami.feature.shell.settings.YouTubeLogo
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.SmartDisplay
import com.tanos.inami.data.YouTubeMusicConnection
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.migration.MigrationSource
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SegmentedListItem

private class ExportGuide(val icon: ImageVector, val app: String, val steps: String)

private val exportGuides = listOf(
    ExportGuide(
        Icons.Rounded.PlayCircle,
        "Spotify",
        "Use Exportify to save playlists as CSV, or request your account data in Spotify's privacy settings and pick the ZIP it sends you.",
    ),
    ExportGuide(
        Icons.Rounded.MusicNote,
        "YouTube Music",
        "In Google Takeout select YouTube and YouTube Music, keep playlists and music library, then pick the ZIP or a CSV from it.",
    ),
    ExportGuide(
        Icons.Rounded.Album,
        "Apple Music / iTunes",
        "On a computer, File › Library › Export Library (all playlists) or Export Playlist (one, as XML or text).",
    ),
    ExportGuide(
        Icons.Rounded.Tune,
        "Poweramp",
        "Export playlists as M3U8 from the playlist menu, and equalizer presets from Equalizer › Presets.",
    ),
    ExportGuide(
        Icons.Rounded.PhoneAndroid,
        "Other Android players",
        "Musicolet, Samsung Music, Auxio, Gramophone, Retro, Oto, BlackPlayer and others: use the playlist's Export or Save as M3U option.",
    ),
    ExportGuide(
        Icons.Rounded.Computer,
        "Desktop players",
        "VLC, foobar2000, Winamp, MusicBee, Windows Media Player: save the playlist as M3U, XSPF, PLS or WPL.",
    ),
    ExportGuide(
        Icons.Rounded.Cloud,
        "Deezer, Tidal, Amazon, SoundCloud",
        "Export through TuneMyMusic or Soundiiz to a CSV file.",
    ),
    ExportGuide(
        Icons.Rounded.GraphicEq,
        "Equalizer apps",
        "AutoEq, Wavelet, Equalizer APO, Peace, EasyEffects, JamesDSP, ViPER, REW and Rockbox presets.",
    ),
    ExportGuide(
        Icons.Rounded.Restore,
        "Inami",
        "A backup from Settings › Backup & import restores settings, playlists and play stats.",
    ),
)

@Composable
internal fun SetupImportPage(
    viewModel: SetupImportViewModel,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var migrating by rememberSaveable { mutableStateOf(state.receipts.isNotEmpty()) }
    val motion = InamiMotion.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.inspect(uri)
    }
    val youTubeConnection by viewModel.youTubeConnection.collectAsStateWithLifecycle()
    val youTubeError by viewModel.youTubeError.collectAsStateWithLifecycle()
    var showYouTubeLogin by rememberSaveable { mutableStateOf(false) }
    val youTube = LocalProviders.current.uis.firstOrNull { it.providerId == ProviderIds.YOUTUBE }
    val cardCount = if (youTube != null) 3 else 2
    if (showYouTubeLogin) {
        youTube?.AccountLoginSheet(
            onDismiss = { showYouTubeLogin = false },
            onLoggedIn = { cookies ->
                showYouTubeLogin = false
                viewModel.connectYouTube(cookies)
            },
        )
    }

    SetupPageLayout(
        page = SetupPage.IMPORT,
        title = "Coming from another app?",
        subtitle = "Bring your playlists, equalizer presets or an Inami backup with you. Nothing is changed in the other app.",
        modifier = modifier,
    ) {
        // The question collapses away once answered with yes, and the import tools grow in where it was.
        AnimatedVisibility(
            visible = !migrating,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(motion.fastEffects()) +
                scaleOut(motion.spatial(), targetScale = 0.94f) +
                shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
        ) {
            SetupSegmentedColumn {
                SetupChoiceCard(
                    corners = OuterCorners.stacked(0, 2),
                    selected = false,
                    radio = true,
                    icon = Icons.Rounded.SwapHoriz,
                    title = "Yes, bring my music over",
                    description = "Import exports from Spotify, YouTube Music, Apple Music, Poweramp and more.",
                    onClick = { migrating = true },
                )
                SetupChoiceCard(
                    corners = OuterCorners.stacked(1, 2),
                    selected = false,
                    radio = true,
                    icon = Icons.Rounded.NewReleases,
                    title = "No, I'm starting fresh",
                    description = "Skip this step. Settings › Backup & import does the same later.",
                    onClick = onNext,
                )
            }
        }
        AnimatedVisibility(
            visible = migrating,
            enter = fadeIn(motion.effects()) +
                slideInVertically(motion.spatial()) { it / 6 } +
                expandVertically(motion.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SetupSegmentedColumn {
                    ImportStepCard(
                        step = state.step,
                        corners = OuterCorners.stacked(0, cardCount),
                        onPick = { picker.launch(arrayOf("*/*")) },
                        onToggle = viewModel::toggle,
                        onToggleAll = viewModel::toggleAll,
                        onConfirm = viewModel::confirm,
                        onDismiss = viewModel::dismiss,
                    )
                    if (youTube != null) {
                        YouTubeLoginCard(
                            connection = youTubeConnection,
                            error = youTubeError,
                            corners = OuterCorners.stacked(1, cardCount),
                            onLogin = { showYouTubeLogin = true },
                        )
                    }
                    SetupChoiceCard(
                        corners = OuterCorners.stacked(cardCount - 1, cardCount),
                        selected = false,
                        icon = Icons.AutoMirrored.Rounded.Undo,
                        title = "Not switching apps",
                        description = "Go back to the question.",
                        onClick = { migrating = false },
                    )
                }
                state.receipts.asReversed().forEach { receipt -> ReceiptRow(receipt) }
                SetupGroupTitle("How to export from your old app")
                ExportGuides()
            }
        }
    }
}

@Composable
private fun YouTubeLoginCard(
    connection: YouTubeMusicConnection,
    error: String?,
    corners: OuterCorners,
    onLogin: () -> Unit,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val connected = connection as? YouTubeMusicConnection.Connected
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = groupShape(corners),
        modifier = Modifier.fillMaxWidth().animateContentSize(motion.spatial()),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                SetupMorphBadge(selected = connected != null, icon = Icons.Rounded.SmartDisplay)
                Column(Modifier.weight(1f)) {
                    Text(
                        if (connected != null) "YouTube Music connected" else "Log in to YouTube",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        if (connected != null) {
                            "${plural(connected.library.playlists.size, "playlist")} and your library are loaded in."
                        } else {
                            "Connecting your account loads your playlists, liked songs and library into Inami."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            AnimatedContent(
                targetState = when (connection) {
                    is YouTubeMusicConnection.Connected -> YouTubeCardState.CONNECTED
                    YouTubeMusicConnection.Loading -> YouTubeCardState.LOADING
                    else -> YouTubeCardState.SIGNED_OUT
                },
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                label = "setupYouTubeLogin",
            ) { state ->
                when (state) {
                    YouTubeCardState.LOADING -> BusyLine("Loading your YouTube Music library")
                    YouTubeCardState.CONNECTED -> Unit
                    YouTubeCardState.SIGNED_OUT -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val message = error ?: (connection as? YouTubeMusicConnection.Error)?.message
                        if (message != null) {
                            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        FilledTonalButton(
                            onClick = {
                                haptic.quickClick()
                                onLogin()
                            },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (message != null) "Try again" else "Log in to YouTube") }
                    }
                }
            }
        }
    }
}

private enum class YouTubeCardState { SIGNED_OUT, LOADING, CONNECTED }

@Composable
internal fun ImportStepCard(
    step: ImportStep,
    corners: OuterCorners,
    onPick: () -> Unit,
    onToggle: (Int) -> Unit,
    onToggleAll: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    mainAction: Boolean = true,
) {
    val motion = InamiMotion.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = groupShape(corners),
        modifier = Modifier.fillMaxWidth().animateContentSize(motion.spatial()),
    ) {
        AnimatedContent(
            targetState = step,
            contentKey = { it::class },
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            label = "setupImportStep",
        ) { current ->
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (current) {
                    ImportStep.Idle -> PickPrompt(onPick, mainAction)
                    ImportStep.Reading -> BusyLine("Reading the file")
                    is ImportStep.Importing -> BusyLine(current.message)
                    is ImportStep.Failed -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text(current.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Close") }
                            FilledTonalButton(onClick = onPick, shapes = ButtonDefaults.shapes()) { Text("Try another file") }
                        }
                    }
                    is ImportStep.Review -> ReviewContent(current, onToggle, onToggleAll, onConfirm, onDismiss)
                }
            }
        }
    }
}

@Composable
private fun PickPrompt(onPick: () -> Unit, mainAction: Boolean) {
    val haptic = LocalHapticController.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        SetupIconBadge(Icons.Rounded.FileOpen)
        Column(Modifier.weight(1f)) {
            Text("Pick an export", style = MaterialTheme.typography.titleSmall)
            Text(
                "M3U, PLS, XSPF, WPL, CSV, XML, JSON or ZIP. Inami works out the rest.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Button(
        onClick = {
            haptic.quickClick()
            onPick()
        },
        shapes = ButtonDefaults.shapes(),
        colors = if (mainAction) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Choose a file") }
}

@Composable
private fun BusyLine(message: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        LoadingIndicator(modifier = Modifier.size(40.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ReviewContent(
    review: ImportStep.Review,
    onToggle: (Int) -> Unit,
    onToggleAll: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var showAll by rememberSaveable { mutableStateOf(false) }
    when (val source = review.source) {
        is MigrationSource.Playlists -> {
            val songs = source.playlists.sumOf { it.tracks.size }
            ReviewHeader(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                title = "${plural(source.playlists.size, "playlist")} · ${plural(songs, "song")}",
                detail = "${source.format.label} · ${source.fileName}",
            )
            if (source.playlists.size > 1) {
                TextButton(onClick = onToggleAll, shapes = ButtonDefaults.shapes()) {
                    Text(if (review.selected.size == source.playlists.size) "Select none" else "Select all")
                }
            }
            val visible = if (showAll) source.playlists else source.playlists.take(COLLAPSED_PLAYLISTS)
            visible.forEachIndexed { index, playlist ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Checkbox(
                        checked = index in review.selected,
                        onCheckedChange = {
                            haptic.toggleSwitch()
                            onToggle(index)
                        },
                    )
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(plural(playlist.tracks.size, "song"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (source.playlists.size > COLLAPSED_PLAYLISTS) {
                TextButton(onClick = { showAll = !showAll }, shapes = ButtonDefaults.shapes()) {
                    Text(if (showAll) "Show fewer" else "Show all ${source.playlists.size}")
                }
            }
            ReviewActions("Import ${plural(review.selected.size, "playlist")}", review.selected.isNotEmpty(), onConfirm, onDismiss)
        }
        is MigrationSource.InamiBackup -> {
            val preview = source.preview
            ReviewHeader(Icons.Rounded.Inventory2, "Inami backup", source.fileName)
            listOfNotNull(
                plural(preview.settingsGroups.size, "settings group").takeIf { preview.settingsGroups.isNotEmpty() },
                plural(preview.playlists.size, "playlist").takeIf { preview.playlists.isNotEmpty() },
                plural(preview.smartPlaylists.size, "smart playlist").takeIf { preview.smartPlaylists.isNotEmpty() },
                "Play stats".takeIf { preview.hasStats },
                "Saved metadata".takeIf { preview.metadataFields.isNotEmpty() },
            ).forEach { line -> SetupFeatureLine(Icons.Rounded.CheckCircle, line) }
            ReviewActions("Restore everything", true, onConfirm, onDismiss)
        }
        is MigrationSource.EqualizerPresets -> {
            val preview = source.preview
            ReviewHeader(Icons.Rounded.GraphicEq, plural(preview.presets.size, "equalizer preset"), "${preview.formatName} · ${source.fileName}")
            preview.presets.take(COLLAPSED_PLAYLISTS).forEach { preset -> SetupFeatureLine(Icons.Rounded.Tune, preset.name) }
            preview.warnings.take(2).forEach { warning ->
                Text(warning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ReviewActions("Save presets", true, onConfirm, onDismiss)
        }
    }
}

@Composable
private fun ReviewHeader(icon: ImageVector, title: String, detail: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        SetupIconBadge(icon, container = MaterialTheme.colorScheme.primaryContainer, content = MaterialTheme.colorScheme.onPrimaryContainer)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ReviewActions(label: String, enabled: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        Button(
            onClick = {
                haptic.successPulse()
                onConfirm()
            },
            enabled = enabled,
            shapes = ButtonDefaults.shapes(),
        ) { Text(label) }
    }
}

@Composable
internal fun ReceiptRow(receipt: ImportReceipt) {
    val icon = when (receipt.kind) {
        ReceiptKind.PLAYLISTS -> Icons.Rounded.LibraryMusic
        ReceiptKind.BACKUP -> Icons.Rounded.Restore
        ReceiptKind.EQUALIZER -> Icons.Rounded.GraphicEq
        ReceiptKind.YOUTUBE -> YouTubeLogo
    }
    SetupNote(icon = icon, text = "${receipt.title}. ${receipt.detail}.", tone = MaterialTheme.colorScheme.secondaryContainer)
}

/** How to get a file out of the app someone comes from. */
@Composable
internal fun ExportGuides() {
    SetupSegmentedColumn {
        exportGuides.forEachIndexed { index, guide -> GuideRow(index, exportGuides.size, guide) }
    }
}

@Composable
private fun GuideRow(index: Int, count: Int, guide: ExportGuide) {
    val motion = InamiMotion.current
    var expanded by rememberSaveable(guide.app) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (expanded) 180f else 0f, motion.spatial(), label = "guideChevron")
    SegmentedListItem(
        index = index,
        count = count,
        onClick = { expanded = !expanded },
        contentPadding = SetupRowPadding,
        modifier = Modifier.animateContentSize(motion.spatial()),
    ) {
        SetupIconBadge(guide.icon)
        Column(Modifier.weight(1f)) {
            Text(guide.app, style = MaterialTheme.typography.titleSmall)
            if (expanded) {
                Text(guide.steps, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(
            Icons.Rounded.ExpandMore,
            contentDescription = if (expanded) "Collapse" else "Expand",
            modifier = Modifier.graphicsLayer { rotationZ = turn },
        )
    }
}

private const val COLLAPSED_PLAYLISTS = 6
