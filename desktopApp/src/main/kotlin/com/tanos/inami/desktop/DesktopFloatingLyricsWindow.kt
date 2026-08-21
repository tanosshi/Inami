package com.tanos.inami.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import com.tanos.inami.app.AppDependencies
import com.tanos.inami.designsystem.SharedInamiTheme
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.lyrics.overlay.FloatingLyricsOverlayContent
import com.tanos.inami.feature.lyrics.overlay.floatingLyricsPresentation
import com.tanos.inami.feature.lyrics.overlay.toFloatingLyricsStyle
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.ThemeMode
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.util.prefs.Preferences
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun DesktopFloatingLyricsWindow(
    dependencies: AppDependencies,
    settings: AppSettings,
) {
    if (!settings.floatingLyricsEnabled) return
    val controller = dependencies.playerController ?: return
    val settingsStore = dependencies.appearanceSettingsStore ?: return
    val playerState by controller.state.collectAsState()
    val positionState by controller.positionState.collectAsState()
    val song = playerState.currentSong
    val lyricsFlow = remember(song?.id, dependencies.lyricsRepository) {
        song?.let { dependencies.lyricsRepository?.observeLyrics(it.id) } ?: flowOf(Lyrics.None)
    }
    val lyrics by lyricsFlow.collectAsState(Lyrics.None)
    val scope = rememberCoroutineScope()
    val placement = remember { FloatingLyricsPlacementStore() }
    val windowState = rememberWindowState(
        width = placement.width.dp,
        height = placement.height.dp,
    )
    val style = settings.toFloatingLyricsStyle()
    val presentation = floatingLyricsPresentation(lyrics, positionState.positionMs)
    val darkTheme = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    Window(
        onCloseRequest = {
            scope.launch { settingsStore.setSettings(settings.copy(floatingLyricsEnabled = false)) }
        },
        title = "Inami floating lyrics",
        state = windowState,
        alwaysOnTop = true,
        undecorated = true,
        transparent = true,
        resizable = !style.locked,
        focusable = !style.locked,
    ) {
        DisposableEffect(window, style.locked) {
            window.background = java.awt.Color(0, 0, 0, 0)
            window.focusableWindowState = !style.locked
            placement.restore(window)
            val listener = object : ComponentAdapter() {
                override fun componentMoved(event: ComponentEvent) = placement.capture(window)
                override fun componentResized(event: ComponentEvent) = placement.capture(window)
            }
            window.addComponentListener(listener)
            onDispose {
                window.removeComponentListener(listener)
                placement.capture(window)
                placement.flush()
            }
        }
        SharedInamiTheme(
            preset = ThemePresets.builtIn(settings.themePresetId),
            darkTheme = darkTheme,
            customSeedColor = settings.customSeedColor,
            amoledDark = settings.amoledDark,
            cornerRadiusDp = settings.cornerRadiusDp,
            appFont = settings.appFont,
            uiPreset = settings.uiPreset,
            animationSpeed = settings.animationSpeed,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (style.locked) Modifier else Modifier.pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                window.setLocation(
                                    window.x + dragAmount.x.roundToInt(),
                                    window.y + dragAmount.y.roundToInt(),
                                )
                            }
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                FloatingLyricsOverlayContent(
                    lines = presentation.lines,
                    activeIndex = presentation.activeIndex,
                    style = style,
                )
                if (!style.locked) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(20.dp)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), CircleShape)
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    window.setSize(
                                        (window.width + dragAmount.x.roundToInt()).coerceIn(240, 900),
                                        (window.height + dragAmount.y.roundToInt()).coerceIn(80, 500),
                                    )
                                }
                            },
                    )
                }
            }
        }
    }
}

private class FloatingLyricsPlacementStore {
    private val prefs = Preferences.userRoot().node("com/tanos/inami/floatingLyricsWindow")
    var width = prefs.getInt("width", 420).coerceIn(240, 900)
        private set
    var height = prefs.getInt("height", 140).coerceIn(80, 500)
        private set
    private var x = prefs.getInt("x", Int.MIN_VALUE)
    private var y = prefs.getInt("y", Int.MIN_VALUE)
    private var restored = false

    fun restore(window: java.awt.Window) {
        if (restored) return
        restored = true
        val saved = Rectangle(x, y, width, height)
        val usableBounds = GraphicsEnvironment.getLocalGraphicsEnvironment()
            .screenDevices
            .flatMap { it.configurations.asIterable() }
            .map { it.bounds }
        if (x != Int.MIN_VALUE && y != Int.MIN_VALUE && usableBounds.any { it.intersects(saved) }) {
            window.setLocation(x, y)
        } else {
            window.setLocationRelativeTo(null)
        }
    }

    fun capture(window: java.awt.Window) {
        if (!window.isShowing) return
        x = window.x
        y = window.y
        width = window.width.coerceIn(240, 900)
        height = window.height.coerceIn(80, 500)
    }

    fun flush() {
        prefs.putInt("x", x)
        prefs.putInt("y", y)
        prefs.putInt("width", width)
        prefs.putInt("height", height)
        prefs.flush()
    }
}
