package com.tanos.inami.feature.shell.lyricseditor

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.MusicOff
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.feature.shell.storage.rememberFileWriteAccessLauncher
import com.tanos.inami.model.PlaybackPositionState
import kotlinx.coroutines.launch

@Composable
fun LyricsEditorScreen(
    songId: Long,
    onNavigateUp: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val viewModel: LyricsEditorViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val position = viewModel.position.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val navigateUp by rememberUpdatedState(onNavigateUp)
    val askForAccess = rememberFileWriteAccessLauncher(viewModel::onAccessResult)

    LaunchedEffect(songId) { viewModel.open(songId) }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is LyricsEditorEvent.Message -> {
                    snackbar.currentSnackbarData?.dismiss()
                    scope.launch { snackbar.showSnackbar(event.text) }
                }
                is LyricsEditorEvent.AskAccess -> askForAccess(event.access)
                LyricsEditorEvent.Saved -> {
                    haptic.successPulse()
                    navigateUp()
                }
            }
        }
    }

    LyricsEditorContent(
        state = state,
        player = player,
        position = position,
        actions = remember(viewModel) { LyricsEditorActions.of(viewModel) },
        snackbar = snackbar,
        onNavigateUp = onNavigateUp,
        contentPadding = contentPadding,
    )
}

/** Everything the editor's parts can ask for; one stable object, so a changed line doesn't rebuild every part. */
internal class LyricsEditorActions(
    val setMode: (LyricsEditorMode) -> Unit = {},
    val setText: (String) -> Unit = {},
    val replaceAll: (String) -> Unit = {},
    val startEmpty: () -> Unit = {},
    val undo: () -> Unit = {},
    val redo: () -> Unit = {},
    val restoreOriginal: () -> Unit = {},
    val togglePlay: () -> Unit = {},
    val rewind: () -> Unit = {},
    val playFrom: (Long) -> Unit = {},
    val tap: (Long) -> Unit = {},
    val stepBack: () -> Unit = {},
    val chooseSyncLine: (Int) -> Unit = {},
    val syncFromStart: () -> Unit = {},
    val nudge: (Long, Long) -> Unit = { _, _ -> },
    val placeNow: (Long) -> Unit = {},
    val shiftAll: (Long) -> Unit = {},
    val openSave: () -> Unit = {},
    val closeSave: () -> Unit = {},
    val setBesideSong: (Boolean) -> Unit = {},
    val save: () -> Unit = {},
) {
    companion object {
        fun of(viewModel: LyricsEditorViewModel) = LyricsEditorActions(
            setMode = viewModel::setMode,
            setText = viewModel::setText,
            replaceAll = viewModel::replaceAll,
            startEmpty = viewModel::startEmpty,
            undo = viewModel::undo,
            redo = viewModel::redo,
            restoreOriginal = viewModel::restoreOriginal,
            togglePlay = viewModel::togglePlay,
            rewind = viewModel::rewind,
            playFrom = viewModel::playFrom,
            tap = viewModel::tap,
            stepBack = viewModel::stepBack,
            chooseSyncLine = viewModel::chooseSyncLine,
            syncFromStart = viewModel::syncFromStart,
            nudge = viewModel::nudge,
            placeNow = viewModel::placeNow,
            shiftAll = viewModel::shiftAll,
            openSave = viewModel::openSave,
            closeSave = viewModel::closeSave,
            setBesideSong = viewModel::setBesideSong,
            save = viewModel::save,
        )
    }
}

@Composable
internal fun LyricsEditorContent(
    state: LyricsEditorState,
    player: EditorPlayback,
    position: State<PlaybackPositionState>,
    actions: LyricsEditorActions,
    snackbar: SnackbarHostState,
    onNavigateUp: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val motion = InamiMotion.current
    val focus = LocalFocusManager.current
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var confirmRestore by rememberSaveable { mutableStateOf(false) }
    val leave = { if (state.changed) confirmDiscard = true else onNavigateUp() }
    BackHandler(enabled = state.changed && !state.saving) { confirmDiscard = true }
    LaunchedEffect(state.mode) { if (state.mode != LyricsEditorMode.WRITE) focus.clearFocus() }

    val ready = state.phase == LyricsEditorPhase.READY
    val bottomInset = maxOf(
        contentPadding.calculateBottomPadding(),
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    )
    Scaffold(
        topBar = {
            InamiTopBar(
                title = "Edit lyrics",
                subtitle = state.title.takeIf(String::isNotBlank),
                onNavigateUp = { if (!state.saving) leave() },
                actions = { if (ready) EditorMenu(state, actions, onRestore = { confirmRestore = true }) },
            )
        },
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = bottomInset + EditorBarClearance)) },
        contentWindowInsets = WindowInsets(0.dp),
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (state.phase) {
                LyricsEditorPhase.LOADING -> LookingForLyrics(canSkip = state.title.isNotBlank(), onSkip = actions.startEmpty)
                LyricsEditorPhase.MISSING -> InamiEmptyState(
                    message = "This song isn't on this phone",
                    icon = Icons.Outlined.MusicOff,
                    hint = "Only songs in this phone's library can have their lyrics edited.",
                    actionLabel = "Go back",
                    onAction = onNavigateUp,
                )
                LyricsEditorPhase.READY -> {
                    ModePicker(state, actions)
                    AnimatedContent(
                        targetState = state.mode,
                        transitionSpec = {
                            (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.96f)) togetherWith fadeOut(motion.fastEffects())
                        },
                        label = "lyricsEditorMode",
                        modifier = Modifier.weight(1f).widthIn(max = EditorMaxWidth),
                    ) { mode ->
                        when (mode) {
                            LyricsEditorMode.WRITE -> LyricsWritePane(state, player, position, actions, bottomInset)
                            LyricsEditorMode.SYNC -> LyricsSyncPane(state, player, position, actions, bottomInset)
                            LyricsEditorMode.ADJUST -> LyricsAdjustPane(state, player, position, actions, bottomInset)
                        }
                    }
                }
            }
        }
    }

    if (state.saveSheet) LyricsSaveSheet(state, actions)
    if (confirmDiscard) {
        EditorQuestion(
            title = "Discard changes?",
            text = "The lyrics stay as they were before you opened this page.",
            confirm = "Discard",
            dismiss = "Keep editing",
            onConfirm = {
                confirmDiscard = false
                onNavigateUp()
            },
            onDismiss = { confirmDiscard = false },
        )
    }
    if (confirmRestore) {
        EditorQuestion(
            title = "Go back to the original?",
            text = "Your version is deleted and the song gets the lyrics it had before. A lyrics file you saved next to the song is put back too.",
            confirm = "Delete my version",
            dismiss = "Keep mine",
            onConfirm = {
                confirmRestore = false
                actions.restoreOriginal()
            },
            onDismiss = { confirmRestore = false },
        )
    }
}

@Composable
private fun LookingForLyrics(canSkip: Boolean, onSkip: () -> Unit) {
    val haptic = LocalHapticController.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            LoadingIndicator()
            Text("Looking for lyrics to start from", style = MaterialTheme.typography.titleMediumEmphasized)
            if (canSkip) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        onSkip()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Start with an empty page") }
            }
        }
    }
}

@Composable
private fun ModePicker(state: LyricsEditorState, actions: LyricsEditorActions) {
    InamiConnectedChoiceGroup(
        options = LyricsEditorMode.entries,
        selected = state.mode,
        onSelect = actions.setMode,
        label = {
            when (it) {
                LyricsEditorMode.WRITE -> "Write"
                LyricsEditorMode.SYNC -> "Sync"
                LyricsEditorMode.ADJUST -> "Adjust"
            }
        },
        icon = {
            when (it) {
                LyricsEditorMode.WRITE -> Icons.Outlined.EditNote
                LyricsEditorMode.SYNC -> Icons.Outlined.TouchApp
                LyricsEditorMode.ADJUST -> Icons.Outlined.Tune
            }
        },
        disabledReason = { if (it != LyricsEditorMode.WRITE && state.document.isBlank) "Write some lyrics first" else null },
        modifier = Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 12.dp),
    )
}

@Composable
private fun EditorMenu(state: LyricsEditorState, actions: LyricsEditorActions, onRestore: () -> Unit) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    InamiTooltip("Undo") {
        IconButton(
            onClick = { haptic.quickClick(); actions.undo() },
            enabled = state.canUndo && !state.saving,
            shapes = IconButtonDefaults.shapes(),
        ) { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo") }
    }
    InamiTooltip("Redo") {
        IconButton(
            onClick = { haptic.quickClick(); actions.redo() },
            enabled = state.canRedo && !state.saving,
            shapes = IconButtonDefaults.shapes(),
        ) { Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo") }
    }
    Box {
        InamiTooltip("More") {
            IconButton(onClick = { haptic.quickClick(); open = true }, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More")
            }
        }
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            InamiDropdownMenuItem(
                text = "Replace with copied text",
                leadingIcon = { Icon(Icons.Outlined.ContentPaste, contentDescription = null) },
                onClick = {
                    open = false
                    actions.replaceAll(context.copiedText())
                },
            )
            InamiDropdownMenuItem(
                text = "Sync again from the start",
                enabled = state.document.isTimed,
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.PlaylistAddCheck, contentDescription = null) },
                onClick = {
                    open = false
                    actions.setMode(LyricsEditorMode.SYNC)
                    actions.syncFromStart()
                },
            )
            InamiDropdownMenuItem(
                text = "Go back to the original",
                enabled = state.edited,
                leadingIcon = { Icon(Icons.Outlined.SettingsBackupRestore, contentDescription = null) },
                onClick = {
                    open = false
                    onRestore()
                },
            )
        }
    }
}

@Composable
private fun EditorQuestion(
    title: String,
    text: String,
    confirm: String,
    dismiss: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { haptic.sectionClose(); onConfirm() }, shapes = ButtonDefaults.shapes()) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(dismiss) } },
    )
}

internal fun Context.copiedText(): String =
    getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()

internal val EditorMaxWidth: Dp = 720.dp

/** Room the floating bar takes at the bottom, its margin included. */
internal val EditorBarClearance: Dp = 104.dp

/** Below this height a pane gives up what the lines can do without. */
internal val ShortPane: Dp = 360.dp
