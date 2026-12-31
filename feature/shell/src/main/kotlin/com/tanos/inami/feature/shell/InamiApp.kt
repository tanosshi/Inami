package com.tanos.inami.feature.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.app.RemoteChrome
import com.tanos.inami.common.diagnostics.TestersBuild
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.AppMessageHost
import com.tanos.inami.designsystem.component.AppMessages
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.diagnostics.BugCatcher
import com.tanos.inami.diagnostics.ProfiledDiagnosticsHost
import com.tanos.inami.feature.shell.health.FeatureSheetHost
import com.tanos.inami.feature.shell.nav.SettingsCategoryDetail
import com.tanos.inami.feature.shell.nav.keyId
import com.tanos.inami.feature.shell.perflab.PerfHudOverlay
import com.tanos.inami.feature.shell.remote.BackendViewModelScope
import com.tanos.inami.feature.shell.remote.RemoteClientViewModel
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.setup.CarSetup
import com.tanos.inami.feature.shell.setup.SetupFlow
import com.tanos.inami.feature.shell.setup.rememberIsCar
import com.tanos.inami.platform.InamiLayoutMode
import com.tanos.inami.provider.ui.ACTION_OPEN_ROUTE_PREFIX

@Composable
fun InamiAppContent(
    modifier: Modifier = Modifier,
    notificationAction: String? = null,
    onNotificationActionConsumed: () -> Unit = {},
    onContentComposed: () -> Unit = {},
    onFirstFrameRendered: () -> Unit = {},
    overlay: @Composable () -> Unit = {},
    appViewModel: AppViewModel = hiltViewModel(),
    albumColorViewModel: AlbumColorViewModel = hiltViewModel(),
    remoteClientViewModel: RemoteClientViewModel = hiltViewModel(),
) {
    val settingsState by appViewModel.settings.collectAsStateWithLifecycle()
    val settings = settingsState
    if (settings == null) {
        // Nothing drawn: the launch window's own day or night colour stays until the theme is known.
        Box(modifier = modifier.fillMaxSize())
        return
    }
    SideEffect(onContentComposed)

    val albumSeed by albumColorViewModel.albumSeed.collectAsStateWithLifecycle()
    val applyAlbumColor = settings.syncThemeToAlbum && albumSeed != null
    val effectiveSeed: Long? =
        if (applyAlbumColor) albumSeed else settings.customSeedColor

    LaunchedEffect(appViewModel, onFirstFrameRendered) {
        withFrameNanos { }
        onFirstFrameRendered()
        appViewModel.onFirstFrameRendered()
    }

    LaunchedEffect(appViewModel) {
        withFrameNanos { }
        appViewModel.messages.collect (AppMessages::show)
    }

    // Detect audio-permission grants/revokes made in system settings while the app was backgrounded.
    val permissionCheckContext = LocalContext.current
    LifecycleResumeEffect(appViewModel) {
        appViewModel.onAudioPermissionResumeCheck(
            permissionCheckContext.hasPermission(requiredAudioPermission()),
        )
        onPauseOrDispose { }
    }

    val themedSettings = settings.copy(customSeedColor = effectiveSeed)

    InamiTheme(settings = themedSettings, coverTintedSurfaces = applyAlbumColor && settings.coverTintedBackgrounds,
        coverTintPlayer = settings.coverTintedPlayer,
    ) {
        CompositionLocalProvider(LocalFeatureHealth provides appViewModel.featureHealth) {
            SmoothThemeTransition(
                transitionKey = listOf(
                    themedSettings.themeMode,
                    themedSettings.amoledDark,
                    themedSettings.themePresetId,
                    themedSettings.useDynamicColor,
                ),
            ) {
                val motion = InamiMotion.current
                var openAfterSetup by rememberSaveable { mutableStateOf<String?>(null) }
                AnimatedContent(
                    targetState = settings.setupCompleted,
                    transitionSpec = {
                        (fadeIn(motion.slowEffects()) + scaleIn(motion.slowSpatial(), initialScale = 0.96f)) togetherWith
                            fadeOut(motion.effects())
                    },
                    label = "setupHandoff",
                ) { setupCompleted ->
                    if (!setupCompleted && rememberIsCar()) {
                        CarSetup(
                            onAudioPermissionGranted = appViewModel::onAudioPermissionGranted,
                            modifier = modifier.fillMaxSize(),
                        )
                        return@AnimatedContent
                    }
                    if (!setupCompleted) {
                        SetupFlow(
                            onExplore = { openAfterSetup = ACTION_OPEN_ROUTE_PREFIX + keyId(SettingsCategoryDetail(SettingsCategory.EXPLORE)) },
                            onAudioPermissionGranted = appViewModel::onAudioPermissionGranted,
                            modifier = modifier.fillMaxSize(),
                        )
                        return@AnimatedContent
                    }
                    val services by remoteClientViewModel.services.collectAsStateWithLifecycle()
                    val remoteClient by remoteClientViewModel.clientSettings.collectAsStateWithLifecycle()
                    RemoteChrome(remoteClient, services, InamiLayoutMode.Compact, modifier.fillMaxSize()) {
                        // Each library gets fresh screens; the previous device's state never shows (D12).
                        BackendViewModelScope(services.key) {
                            CompositionLocalProvider(
                                com.tanos.inami.app.LocalRecycleBinEnabled provides settings.libraryDisplay.recycleBinEnabled,
                            ) {
                                InamiShell(
                                    settings = settings,
                                    notificationAction = notificationAction ?: openAfterSetup,
                                    onNotificationActionConsumed = {
                                        if (notificationAction != null) onNotificationActionConsumed() else openAfterSetup = null
                                    },
                                    onAudioPermissionGranted = appViewModel::onAudioPermissionGranted,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
            FeatureSheetHost()
            overlay()
        }
        Box(Modifier.fillMaxSize()) {
            // Clears the mini player and the navigation bar's own row.
            AppMessageHost(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp))
        }
        ProfiledDiagnosticsHost()
        BugCatcher()
        if (TestersBuild.enabled) PerfHudOverlay()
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
