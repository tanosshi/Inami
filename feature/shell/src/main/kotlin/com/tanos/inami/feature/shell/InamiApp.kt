package com.tanos.inami.feature.shell

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.graphics.toArgb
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
    albumColorViewModel: AlbumColorViewModel = hiltViewModel(),
) {
    val settings by appViewModel.settings.collectAsStateWithLifecycle()
    val albumSeed by albumColorViewModel.albumSeed.collectAsStateWithLifecycle()
    val applyAlbumColor = settings.uiPreset == UiPreset.DEFAULT && settings.syncThemeToAlbum && albumSeed != null
    val animatedSeedColor by animateColorAsState(
        targetValue = Color(albumSeed ?: settings.customSeedColor ?: 0xFF6750A4L),
        animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing),
        label = "albumSeed",
    )
    val effectiveSeed: Long? =
        if (applyAlbumColor) animatedSeedColor.toArgb().toLong() and 0xFFFFFFFFL else settings.customSeedColor

    LaunchedEffect(appViewModel) {
        withFrameNanos { }
        appViewModel.onFirstFrameRendered()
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
            transitionKey = themedSettings.themeMode to themedSettings.amoledDark,
        ) {
            InamiShell(
                settings = settings,
                notificationAction = notificationAction,
                onNotificationActionConsumed = onNotificationActionConsumed,
                onAudioPermissionGranted = appViewModel::onAudioPermissionGranted,
                modifier = modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun SmoothThemeTransition(
    transitionKey: Any,
    content: @Composable () -> Unit,
) {
    val currentSurface = androidx.compose.material3.MaterialTheme.colorScheme.surface
    var previousSurface by remember { mutableStateOf(currentSurface) }
    var overlayColor by remember { mutableStateOf(Color.Transparent) }
    var initialized by remember { mutableStateOf(false) }
    val overlayAlpha = remember { Animatable(0f) }
    val themeChangedThisFrame = initialized && previousSurface != currentSurface
    val visibleOverlayColor = if (themeChangedThisFrame) previousSurface else overlayColor

    LaunchedEffect(transitionKey, currentSurface) {
        if (!initialized) {
            initialized = true
            previousSurface = currentSurface
            return@LaunchedEffect
        }
        if (previousSurface == currentSurface) return@LaunchedEffect

        overlayColor = previousSurface
        previousSurface = currentSurface
        overlayAlpha.snapTo(0.86f)
        overlayAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        )
    }

    Box(Modifier.fillMaxSize()) {
        content()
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
