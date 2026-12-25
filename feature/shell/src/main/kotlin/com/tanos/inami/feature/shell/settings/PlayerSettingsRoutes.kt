package com.tanos.inami.feature.shell.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.feature.player.PlayerAppearanceViewModel
import com.tanos.inami.feature.player.PlayerViewModel
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.changeFrom
import com.tanos.inami.model.toPlayerLook
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ui.LocalProviders

@Composable
fun ProgressBarStyleRoute(
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    ProgressBarStyleScreen(
        defaultStyle = settings.progressBarStyle,
        stateStyles = settings.progressBarStateStyles,
        fluid = settings.fluidProgressEnabled,
        onDefaultStyleSelected = viewModel::setProgressBarStyle,
        onStateStylesChange = viewModel::setProgressBarStateStyles,
        onFluidChange = viewModel::setFluidProgressEnabled,
        contentPadding = contentPadding,
    )
}

@Composable
fun PlayerLookRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenProgressStyles: () -> Unit = {},
    onSimpleModeChange: (Boolean) -> Unit = {},
    onDone: (() -> Unit)? = null,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = hiltViewModel(),
    appearanceViewModel: PlayerAppearanceViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val session by settingsViewModel.lookSession.collectAsStateWithLifecycle()
    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val palette by appearanceViewModel.previewPalette.collectAsStateWithLifecycle()
    val customLook by settingsViewModel.customPlayerLook.collectAsStateWithLifecycle()
    val active = remember(settings) { settings.activeLook() }
    val undoLabels = remember(session.look, session.history) {
        val states = session.history + session.look
        (1..minOf(states.lastIndex, 10)).map { steps ->
            states[states.size - steps].changeFrom(states[states.size - steps - 1]) ?: "Look change"
        }
    }
    val play = LocalProviders.current.channel == DistributionChannel.PLAY
    val presets = remember(play) { availablePlayerLooks(play) }

    val writeFailed by settingsViewModel.lookWriteFailed.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(writeFailed) {
        if (writeFailed) {
            settingsViewModel.clearLookWriteFailed()
            snackbar.showSnackbar("Couldn't save the look, so the last change was undone")
        }
    }

    var mode by rememberSaveable { mutableStateOf(PlayerLookMode.CHOOSER) }
    var simplePage by rememberSaveable { mutableStateOf(0) }
    BackHandler(enabled = mode != PlayerLookMode.CHOOSER) { mode = PlayerLookMode.CHOOSER }
    LaunchedEffect(mode) { onSimpleModeChange(mode == PlayerLookMode.SIMPLE) }
    DisposableEffect(Unit) { onDispose { onSimpleModeChange(false) } }

    Box(modifier) {
    when (mode) {
        PlayerLookMode.CHOOSER -> PlayerLookModeChooser(
            onSimple = { mode = PlayerLookMode.SIMPLE },
            onAdvanced = { mode = PlayerLookMode.ADVANCED },
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        )

        PlayerLookMode.SIMPLE -> {
            val sampleArtwork by appearanceViewModel.sampleArtworkUri.collectAsStateWithLifecycle()
            val samplePalette by appearanceViewModel.samplePalette.collectAsStateWithLifecycle()
            PlayerLookSimpleScreen(
                look = session.look,
                active = active,
                canUndo = session.canUndo,
                canRedo = session.canRedo,
                presets = presets,
                savedLooks = settings.savedPlayerLooks,
                customLook = customLook?.toPlayerLook(),
                settings = settings,
                artworkUri = sampleArtwork,
                palette = samplePalette,
                onEdit = settingsViewModel::editPlayerLook,
                onUndo = settingsViewModel::undoPlayerLook,
                onRedo = settingsViewModel::redoPlayerLook,
                onApplyPreset = settingsViewModel::applyPlayerLookPreset,
                onApplySaved = settingsViewModel::applySavedPlayerLook,
                onApplyCustom = { look -> settingsViewModel.applyPlayerLookSnapshot(look) },
                onSaveCurrent = settingsViewModel::saveCurrentPlayerLook,
                onOpenAdvanced = { mode = PlayerLookMode.ADVANCED },
                onBack = { mode = PlayerLookMode.CHOOSER },
                onDone = onDone ?: { mode = PlayerLookMode.CHOOSER },
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                initialTopic = simplePage,
                onTopicChange = { simplePage = it },
            )
        }

        PlayerLookMode.ADVANCED -> PlayerLookScreen(
        settings = settings,
        look = session.look,
        active = active,
        canUndo = session.canUndo,
        canRedo = session.canRedo,
        edited = session.edited,
        undoLabels = undoLabels,
        baseline = session.base,
        presets = presets,
        savedLooks = settings.savedPlayerLooks,
        customLook = customLook?.toPlayerLook(),
        songTitle = playerState.currentSong?.title ?: stringResource(R.string.settings_the_disappearance),
        songArtist = playerState.currentSong?.artist ?: stringResource(R.string.settings_hatsune_miku),
        artworkUri = playerState.currentSong?.artworkUri,
        palette = palette,
        onEdit = settingsViewModel::editPlayerLook,
        onUndo = settingsViewModel::undoPlayerLook,
        onUndoSteps = settingsViewModel::undoSeveralPlayerLook,
        onRedo = settingsViewModel::redoPlayerLook,
        onRevert = settingsViewModel::revertPlayerLook,
        onApplyPreset = settingsViewModel::applyPlayerLookPreset,
        onApplySaved = settingsViewModel::applySavedPlayerLook,
        onApplyCustom = { look -> settingsViewModel.applyPlayerLookSnapshot(look) },
        onSaveCurrent = settingsViewModel::saveCurrentPlayerLook,
        onImportLook = settingsViewModel::importPlayerLook,
        onRenameSaved = settingsViewModel::renameSavedPlayerLook,
        onDeleteSaved = settingsViewModel::deleteSavedPlayerLook,
        onOpenProgressStyles = onOpenProgressStyles,
        onSwitchToSimple = { mode = PlayerLookMode.SIMPLE },
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        )
    }
    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(contentPadding).padding(bottom = 88.dp))
    }
}
