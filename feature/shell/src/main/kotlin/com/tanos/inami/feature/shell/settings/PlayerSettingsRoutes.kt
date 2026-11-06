package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.player.PlayerAppearanceViewModel
import com.tanos.inami.feature.player.PlayerViewModel
import com.tanos.inami.model.AppSettings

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
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = hiltViewModel(),
    appearanceViewModel: PlayerAppearanceViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val palette by appearanceViewModel.previewPalette.collectAsStateWithLifecycle()
    val customLook by settingsViewModel.customPlayerLook.collectAsStateWithLifecycle()
    var undoSnapshot by remember { mutableStateOf<AppSettings?>(null) }
    fun rememberUndo() { undoSnapshot = settings }
    PlayerLookScreen(
        settings = settings,
        songTitle = playerState.currentSong?.title ?: "The Disappearance",
        songArtist = playerState.currentSong?.artist ?: "Hatsune Miku",
        artworkUri = playerState.currentSong?.artworkUri,
        contentPadding = contentPadding,
        palette = palette,
        onOpenProgressStyles = onOpenProgressStyles,
        canUndo = undoSnapshot != null,
        onUndo = {
            undoSnapshot?.let(settingsViewModel::restorePlayerLook)
            undoSnapshot = null
        },
        onPresetSelected = { rememberUndo(); settingsViewModel.applyPlayerLookPreset(it) },
        customLook = customLook,
        onCustomSelected = { rememberUndo(); settingsViewModel.restorePlayerLook(it) },
        onSavedSelected = { rememberUndo(); settingsViewModel.applySavedPlayerLook(it) },
        onRenameSaved = settingsViewModel::renameSavedPlayerLook,
        onDeleteSaved = settingsViewModel::deleteSavedPlayerLook,
        onStyleChange = { transform -> rememberUndo(); settingsViewModel.updatePlayerStyle(transform) },
        onTopBarStyleChange = { rememberUndo(); settingsViewModel.setPlayerTopBarStyle(it) },
        onPlayerLayoutChange = { rememberUndo(); settingsViewModel.setDefaultPlayerLayout(it) },
        onActionPositionChange = { action, position -> rememberUndo(); settingsViewModel.setPlayerActionPosition(action, position) },
        onMoveAction = { action, direction -> rememberUndo(); settingsViewModel.movePlayerAction(action, direction) },
        onArtworkTapLyricsChange = { rememberUndo(); settingsViewModel.setPlayerArtworkTapShowsLyrics(it) },
        onAlwaysLyricsChange = { rememberUndo(); settingsViewModel.setPlayerAlwaysShowLyrics(it) },
        onCenterTrackInfoChange = { rememberUndo(); settingsViewModel.setPlayerCenterTrackInfo(it) },
        onPlayCornerRadiusChange = { rememberUndo(); settingsViewModel.setPlayerPlayButtonCornerRadiusDp(it) },
        onPlayWideChange = { rememberUndo(); settingsViewModel.setPlayerPlayButtonWide(it) },
        onPlayAnimateRadiusChange = { rememberUndo(); settingsViewModel.setPlayerPlayButtonAnimateRadius(it) },
        onPlayPlayingRadiusChange = { rememberUndo(); settingsViewModel.setPlayerPlayButtonPlayingRadiusDp(it) },
        onOneLineLyricChange = { rememberUndo(); settingsViewModel.setPlayerShowOneLineLyric(it) },
        onOneLineLyricSizeChange = { rememberUndo(); settingsViewModel.setPlayerOneLineLyricsFontScalePercent(it) },
        onShowSeparatorChange = { rememberUndo(); settingsViewModel.setPlayerShowSectionSeparator(it) },
        onDragHandleChange = { rememberUndo(); settingsViewModel.setPlayerShowDragHandle(it) },
        onBackChange = { rememberUndo(); settingsViewModel.setPlayerTopShowBack(it) },
        onSongPropertiesChange = { rememberUndo(); settingsViewModel.setPlayerTopShowSongProperties(it) },
        onFluidChange = { rememberUndo(); settingsViewModel.setFluidProgressEnabled(it) },
        onVendorToggle = { toggle, shown -> rememberUndo(); settingsViewModel.setVendorPlayerToggle(toggle, shown) },
        onVendorAnimationSpeedChange = settingsViewModel::setVendorAnimationSpeed,
        onShrinkCoverChange = settingsViewModel::setDiscodShrinkCoverOnPause,
        onClassicStyleChange = { rememberUndo(); settingsViewModel.setClassicPlayerStyle(it) },
        modifier = modifier,
    )
}
