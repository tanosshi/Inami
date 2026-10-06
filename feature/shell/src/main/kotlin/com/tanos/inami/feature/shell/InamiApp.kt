package com.tanos.inami.feature.shell

import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.app.RemoteChrome
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.feature.shell.remote.BackendViewModelScope
import com.tanos.inami.feature.shell.remote.RemoteClientViewModel
import com.tanos.inami.platform.InamiLayoutMode
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.UiPreset

@Composable
fun InamiAppContent(
    modifier: Modifier = Modifier,
    notificationAction: String? = null,
    onNotificationActionConsumed: () -> Unit = {},
    onFirstFrameRendered: () -> Unit = {},
    appViewModel: AppViewModel = hiltViewModel(),
    albumColorViewModel: AlbumColorViewModel = hiltViewModel(),
    remoteClientViewModel: RemoteClientViewModel = hiltViewModel(),
) {
    val settingsState by appViewModel.settings.collectAsStateWithLifecycle()
    val settings = settingsState
    if (settings == null) {
        Box(modifier = modifier.fillMaxSize().background(Color.Black))
        return
    }

    val albumSeed by albumColorViewModel.albumSeed.collectAsStateWithLifecycle()
    val applyAlbumColor = settings.uiPreset == UiPreset.DEFAULT && settings.syncThemeToAlbum && albumSeed != null
    val effectiveSeed: Long? =
        if (applyAlbumColor) albumSeed else settings.customSeedColor

    LaunchedEffect(appViewModel, onFirstFrameRendered) {
        withFrameNanos { }
        onFirstFrameRendered()
        appViewModel.onFirstFrameRendered()
    }

    // Detect audio-permission grants/revokes made in system settings while the app was backgrounded.
    val permissionCheckContext = LocalContext.current
    LifecycleResumeEffect(appViewModel) {
        appViewModel.onAudioPermissionResumeCheck(
            permissionCheckContext.hasPermission(requiredAudioPermission()),
        )
        onPauseOrDispose { }
    }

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
        UiPreset.DEFAULT -> settings.copy(customSeedColor = effectiveSeed)
    }

    InamiTheme(settings = themedSettings) {
        SmoothThemeTransition(
            transitionKey = listOf(
                themedSettings.themeMode,
                themedSettings.amoledDark,
                themedSettings.themePresetId,
                themedSettings.useDynamicColor,
            ),
        ) {
            val services by remoteClientViewModel.services.collectAsStateWithLifecycle()
            val remoteClient by remoteClientViewModel.clientSettings.collectAsStateWithLifecycle()
            RemoteChrome(remoteClient, services, InamiLayoutMode.Compact, modifier.fillMaxSize()) {
                // Each library gets fresh screens; the previous device's state never shows (D12).
                BackendViewModelScope(services.key) {
                    InamiShell(
                        settings = settings,
                        notificationAction = notificationAction,
                        onNotificationActionConsumed = onNotificationActionConsumed,
                        onAudioPermissionGranted = appViewModel::onAudioPermissionGranted,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SmoothThemeTransition(
    transitionKey: Any,
    content: @Composable () -> Unit,
) {
    val motion = InamiMotion.current
    val currentSurface = androidx.compose.material3.MaterialTheme.colorScheme.surface
    var previousSurface by remember { mutableStateOf(currentSurface) }
    var previousKey by remember { mutableStateOf(transitionKey) }
    var overlayColor by remember { mutableStateOf(Color.Transparent) }
    var initialized by remember { mutableStateOf(false) }
    val overlayAlpha = remember { Animatable(0f) }
    // Only a discrete theme switch (mode / amoled / preset / dynamic colour) crossfades.
    // Album-cover sync drifts the surface on every song, which must never flash.
    val discreteChange = initialized && previousKey != transitionKey
    val themeChangedThisFrame = discreteChange && previousSurface != currentSurface
    val visibleOverlayColor = if (themeChangedThisFrame) previousSurface else overlayColor

    LaunchedEffect(transitionKey, currentSurface) {
        if (!initialized) {
            initialized = true
            previousSurface = currentSurface
            previousKey = transitionKey
            return@LaunchedEffect
        }
        if (previousKey != transitionKey && previousSurface != currentSurface) {
            overlayColor = previousSurface
            overlayAlpha.snapTo(0.86f)
            overlayAlpha.animateTo(
                targetValue = 0f,
                animationSpec = motion.effects(),
            )
        }
        previousSurface = currentSurface
        previousKey = transitionKey
    }

    Box(Modifier.fillMaxSize()) {
        content()
        if (themeChangedThisFrame || overlayAlpha.value > 0f) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = if (themeChangedThisFrame) 0.86f else overlayAlpha.value
                    }
                    .background(visibleOverlayColor),
            )
        }
    }
}
