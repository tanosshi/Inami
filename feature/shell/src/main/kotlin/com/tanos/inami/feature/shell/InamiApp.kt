package com.tanos.inami.feature.shell

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.UiPreset

@Composable
fun InamiAppContent(
    modifier: Modifier = Modifier,
    notificationAction: String? = null,
    onNotificationActionConsumed: () -> Unit = {},
    appViewModel: AppViewModel = hiltViewModel(),
) {
    val settings by appViewModel.settings.collectAsStateWithLifecycle()

    val themedSettings = when (settings.uiPreset) {
        UiPreset.SPOTIFY -> settings.copy(
            themePresetId = ThemePresetId.SPOTIFY_REPLICA,
            themeMode = ThemeMode.DARK,
            useDynamicColor = false,
            customSeedColor = null,
        )
        UiPreset.YOUTUBE_MUSIC -> settings.copy(
            themePresetId = ThemePresetId.YOUTUBE_MUSIC,
            themeMode = ThemeMode.DARK,
            useDynamicColor = false,
            customSeedColor = null,
        )
        UiPreset.SAMSUNG_MUSIC -> settings.copy(
            themePresetId = ThemePresetId.SAMSUNG_MUSIC,
            themeMode = ThemeMode.DARK,
            useDynamicColor = false,
            customSeedColor = null,
        )
        UiPreset.DEFAULT -> settings
    }

    InamiTheme(settings = themedSettings) {
        InamiShell(
            settings = settings,
            notificationAction = notificationAction,
            onNotificationActionConsumed = onNotificationActionConsumed,
            modifier = modifier.fillMaxSize(),
        )
    }
}
