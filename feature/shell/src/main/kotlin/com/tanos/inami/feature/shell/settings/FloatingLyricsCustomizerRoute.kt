package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun FloatingLyricsCustomizerRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    FloatingLyricsCustomizerScreen(
        settings = settings,
        modifier = modifier,
        contentPadding = contentPadding,
        onBgColorChange = viewModel::setFloatingLyricsBgColor,
        onTextColorChange = viewModel::setFloatingLyricsTextColor,
        onFontChange = viewModel::setFloatingLyricsFont,
        onFontSizeChange = viewModel::setFloatingLyricsFontSizeSp,
        onCornerRadiusChange = viewModel::setFloatingLyricsCornerRadiusDp,
        onPaddingChange = viewModel::setFloatingLyricsPaddingDp,
        onLineCountChange = viewModel::setFloatingLyricsLineCount,
        onLockedChange = viewModel::setFloatingLyricsLocked,
        onAnimationChange = viewModel::setFloatingLyricsAnimation,
        onOpacityChange = viewModel::setFloatingLyricsOpacity,
        onNoBackgroundChange = viewModel::setFloatingLyricsNoBackground,
        onAutoContrastChange = viewModel::setFloatingLyricsAutoContrast,
    )
}
