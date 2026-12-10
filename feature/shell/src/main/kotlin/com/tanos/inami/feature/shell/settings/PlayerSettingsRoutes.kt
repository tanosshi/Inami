package com.tanos.inami.feature.shell.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.player.PlayerAppearanceViewModel
import com.tanos.inami.feature.player.PlayerViewModel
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
        (1..minOf(states.lastIndex, 10)).mapNotNull { steps ->
            states[states.size - steps].changeFrom(states[states.size - steps - 1])
        }
    }
    val play = LocalProviders.current.channel == DistributionChannel.PLAY
    val presets = remember(play) { availablePlayerLooks(play) }

    var mode by rememberSaveable { mutableStateOf(PlayerLookMode.CHOOSER) }
    var simplePage by rememberSaveable { mutableStateOf(0) }
    BackHandler(enabled = mode != PlayerLookMode.CHOOSER) { mode = PlayerLookMode.CHOOSER }
    LaunchedEffect(mode) { onSimpleModeChange(mode == PlayerLookMode.SIMPLE) }
    DisposableEffect(Unit) { onDispose { onSimpleModeChange(false) } }

    when (mode) {
        PlayerLookMode.CHOOSER -> PlayerLookModeChooser(
            onSimple = { mode = PlayerLookMode.SIMPLE },
            onAdvanced = { mode = PlayerLookMode.ADVANCED },
            modifier = modifier,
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
                modifier = modifier,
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
        songTitle = playerState.currentSong?.title ?: "The Disappearance",
        songArtist = playerState.currentSong?.artist ?: "Hatsune Miku",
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
        modifier = modifier,
        contentPadding = contentPadding,
        )
    }
}
