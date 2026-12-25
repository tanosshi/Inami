package com.tanos.inami.feature.shell.setup

import androidx.compose.ui.res.stringResource
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SpotifyLogo
import com.tanos.inami.feature.shell.settings.YouTubeLogo
import com.tanos.inami.model.OnlineService
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.accountUi
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import com.tanos.inami.data.YouTubeMusicConnection
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Restore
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.migration.MigrationSource
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController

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
internal fun SetupImportPage(viewModel: SetupImportViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val connections by viewModel.connections.collectAsStateWithLifecycle()
    val loginErrors by viewModel.loginErrors.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.inspect(uri)
    }
    var loggingInTo by rememberSaveable { mutableStateOf<OnlineService?>(null) }
    val providers = LocalProviders.current
    val services = remember(providers) { listOf(OnlineService.SPOTIFY, OnlineService.YOUTUBE_MUSIC).filter { providers.accountUi(it) != null } }
    loggingInTo?.let { service ->
        providers.accountUi(service)?.AccountLoginSheet(
            onDismiss = { loggingInTo = null },
            onLoggedIn = { session ->
                loggingInTo = null
                viewModel.connect(service, session)
            },
        )
    }

    SetupPageLayout(
        page = SetupPage.IMPORT,
        title = stringResource(R.string.setup_coming_from_another_app),
        subtitle = stringResource(R.string.setup_bring_your_playlists_equalizer_presets_or),
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SetupSegmentedColumn {
                services.forEachIndexed { index, service ->
                    AccountLoginCard(
                        service = service,
                        connection = connections[service],
                        error = loginErrors[service],
                        corners = OuterCorners.stacked(index, services.size + 1),
                        onLogin = { loggingInTo = service },
                    )
                }
                ImportStepCard(
                    step = state.step,
                    corners = OuterCorners.stacked(services.size, services.size + 1),
                    onPick = { picker.launch(arrayOf("*/*")) },
                    onToggle = viewModel::toggle,
                    onToggleAll = viewModel::toggleAll,
                    onConfirm = viewModel::confirm,
                    onDismiss = viewModel::dismiss,
                    mainAction = services.isEmpty(),
                )
            }
            state.receipts.asReversed().forEach { receipt -> ReceiptRow(receipt) }
            SetupGroupTitle(stringResource(R.string.setup_guides_to_export))
            ExportGuides()
        }
    }
}

@Composable
private fun AccountLoginCard(
    service: OnlineService,
    connection: YouTubeMusicConnection,
    error: String?,
    corners: OuterCorners,
    onLogin: () -> Unit,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val spotify = service == OnlineService.SPOTIFY
    val connected = connection as? YouTubeMusicConnection.Connected
    val problem = error ?: (connection as? YouTubeMusicConnection.Error)?.message
    val state = when {
        connected != null -> LoginState.CONNECTED
        connection == YouTubeMusicConnection.Loading -> LoginState.LOADING
        else -> LoginState.SIGNED_OUT
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = groupShape(corners),
        modifier = Modifier.fillMaxWidth().animateContentSize(motion.spatial()),
    ) {
        Row(
            modifier = Modifier.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SetupMorphBadge(selected = connected != null, icon = if (spotify) SpotifyLogo else YouTubeLogo, size = 32.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (connected != null) R.string.setup_connected else R.string.setup_log_in_to, service.label),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    when {
                        connected != null -> stringResource(R.string.setup_loaded, plural(connected.library.playlists.size, "playlist"))
                        state == LoginState.LOADING -> stringResource(R.string.setup_loading_your_playlists)
                        problem != null -> problem
                        spotify -> stringResource(R.string.setup_spotify_loads)
                        else -> stringResource(R.string.setup_youtube_loads)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state == LoginState.SIGNED_OUT && problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedContent(targetState = state, transitionSpec = motion.crossfade(), label = "setupAccountLogin") { shown ->
                when (shown) {
                    LoginState.LOADING -> LoadingIndicator(Modifier.size(48.dp))
                    LoginState.CONNECTED -> Unit
                    LoginState.SIGNED_OUT -> FilledTonalButton(
                        onClick = {
                            haptic.quickClick()
                            onLogin()
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(if (problem != null) R.string.shell_try_again else R.string.setup_log_in)) }
                }
            }
        }
    }
}

private enum class LoginState { SIGNED_OUT, LOADING, CONNECTED }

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
                    ImportStep.Reading -> BusyLine(stringResource(R.string.setup_reading_the_file))
                    is ImportStep.Importing -> BusyLine(current.message)
                    is ImportStep.Failed -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text(current.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_close)) }
                            FilledTonalButton(onClick = onPick, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.setup_try_another_file)) }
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
            Text(stringResource(R.string.setup_pick_an_export), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.setup_m3u_pls_xspf_wpl_csv_xml_json),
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
    ) { Text(stringResource(R.string.setup_choose_a_file)) }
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
                    Text(if (review.selected.size == source.playlists.size) stringResource(R.string.shell_select_none) else stringResource(R.string.shell_select_all))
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
                    Text(if (showAll) stringResource(R.string.setup_show_fewer) else stringResource(R.string.shell_show_all, source.playlists.size))
                }
            }
            ReviewActions(stringResource(R.string.shell_import, plural(review.selected.size, "playlist")), review.selected.isNotEmpty(), onConfirm, onDismiss)
        }
        is MigrationSource.InamiBackup -> {
            val preview = source.preview
            ReviewHeader(Icons.Rounded.Inventory2, stringResource(R.string.setup_inami_backup), source.fileName)
            listOfNotNull(
                plural(preview.settingsGroups.size, stringResource(R.string.setup_settings_group)).takeIf { preview.settingsGroups.isNotEmpty() },
                plural(preview.playlists.size, "playlist").takeIf { preview.playlists.isNotEmpty() },
                plural(preview.smartPlaylists.size, stringResource(R.string.setup_smart_playlist)).takeIf { preview.smartPlaylists.isNotEmpty() },
                stringResource(R.string.setup_play_stats).takeIf { preview.hasStats },
                stringResource(R.string.setup_saved_metadata).takeIf { preview.metadataFields.isNotEmpty() },
            ).forEach { line -> SetupFeatureLine(Icons.Rounded.CheckCircle, line) }
            ReviewActions(stringResource(R.string.setup_restore_everything), true, onConfirm, onDismiss)
        }
        is MigrationSource.EqualizerPresets -> {
            val preview = source.preview
            ReviewHeader(Icons.Rounded.GraphicEq, plural(preview.presets.size, stringResource(R.string.setup_equalizer_preset)), "${preview.formatName} · ${source.fileName}")
            preview.presets.take(COLLAPSED_PLAYLISTS).forEach { preset -> SetupFeatureLine(Icons.Rounded.Tune, preset.name) }
            preview.warnings.take(2).forEach { warning ->
                Text(warning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ReviewActions(stringResource(R.string.shell_save_presets), true, onConfirm, onDismiss)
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
        TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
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
        ReceiptKind.SPOTIFY -> SpotifyLogo
    }
    SetupNote(icon = icon, text = "${receipt.title}. ${receipt.detail}.", tone = MaterialTheme.colorScheme.secondaryContainer)
}

/** How to get a file out of the app someone comes from. */
@Composable
internal fun ExportGuides() {
    SetupSegmentedColumn {
        exportGuides.forEachIndexed { index, guide ->
            SetupExpandableRow(index, exportGuides.size, guide.icon, guide.app) {
                Text(guide.steps, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private const val COLLAPSED_PLAYLISTS = 6
