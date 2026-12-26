package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.feature.player.PlayerAppearanceViewModel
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
    advanced: Boolean,
    onAdvancedChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenProgressStyles: () -> Unit = {},
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    appearanceViewModel: PlayerAppearanceViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val session by settingsViewModel.lookSession.collectAsStateWithLifecycle()
    val previewSong by appearanceViewModel.previewSong.collectAsStateWithLifecycle()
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

    var simplePage by rememberSaveable { mutableStateOf(0) }

    // Each editor keeps its open section and sheet height while the other one is shown.
    val editors = rememberSaveableStateHolder()
    Box(modifier) {
    editors.SaveableStateProvider(if (advanced) "advanced" else "simple") {
    when (advanced) {
        false -> {
            PlayerLookSimpleScreen(
                look = session.look,
                active = active,
                canUndo = session.canUndo,
                canRedo = session.canRedo,
                presets = presets,
                savedLooks = settings.savedPlayerLooks,
                customLook = customLook?.toPlayerLook(),
                settings = settings,
                song = previewSong,
                onEdit = settingsViewModel::editPlayerLook,
                onUndo = settingsViewModel::undoPlayerLook,
                onRedo = settingsViewModel::redoPlayerLook,
                onApplyPreset = settingsViewModel::applyPlayerLookPreset,
                onApplySaved = settingsViewModel::applySavedPlayerLook,
                onApplyCustom = { look -> settingsViewModel.applyPlayerLookSnapshot(look) },
                onSaveCurrent = settingsViewModel::saveCurrentPlayerLook,
                onOpenAdvanced = { onAdvancedChange(true) },
                onBack = onBack,
                onDone = onClose,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                initialTopic = simplePage,
                onTopicChange = { simplePage = it },
            )
        }

        true -> PlayerLookScreen(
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
        song = previewSong,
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
        onSwitchToSimple = { onAdvancedChange(false) },
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        )
    }
    }
    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(contentPadding).padding(bottom = 88.dp))
    }
}
