package com.tanos.inami.feature.shell.setup

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapCalls
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.isDynamicColorSupported
import com.tanos.inami.feature.shell.settings.look.icon
import com.tanos.inami.feature.shell.settings.playback.label
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ColorSource
import com.tanos.inami.model.SongTransition
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.colorSource
import com.tanos.inami.model.hasOwnAccent
import com.tanos.inami.model.songTransition

@Composable
internal fun SetupPersonalizePage(
    settings: AppSettings,
    viewModel: SetupViewModel,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val systemDark = isSystemInDarkTheme()
    val showAmoled = settings.themeMode == ThemeMode.DARK || (settings.themeMode == ThemeMode.SYSTEM && systemDark)
    val coloursIndex = if (showAmoled) 2 else 1
    val vibrationsIndex = coloursIndex + 1
    val appearanceRows = vibrationsIndex + 1

    SetupPageLayout(
        page = SetupPage.PERSONALIZE,
        title = "Make it feel like yours",
        subtitle = "Changes show right away. Everything here is also in Settings.",
        modifier = modifier,
    ) {
        SetupGroupTitle("Appearance theme")
        SetupSegmentedColumn {
            SetupSegment(index = 0, count = appearanceRows) {
                SetupConnectedChoice(
                    options = ThemeMode.entries,
                    selected = settings.themeMode,
                    onSelect = viewModel::setThemeMode,
                    label = { mode ->
                        when (mode) {
                            ThemeMode.SYSTEM -> "Device"
                            ThemeMode.LIGHT -> "Light"
                            ThemeMode.DARK -> "Dark"
                        }
                    },
                    icon = { mode ->
                        when (mode) {
                            ThemeMode.SYSTEM -> Icons.Rounded.PhoneAndroid
                            ThemeMode.LIGHT -> Icons.Rounded.LightMode
                            ThemeMode.DARK -> Icons.Rounded.DarkMode
                        }
                    },
                )
            }
            AnimatedVisibility(
                visible = showAmoled,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                SetupSwitchItem(
                    index = 1,
                    count = appearanceRows,
                    icon = Icons.Rounded.Contrast,
                    title = "AMOLED dark",
                    description = "Pure black backgrounds.",
                    checked = settings.amoledDark,
                    onCheckedChange = viewModel::setAmoledDark,
                )
            }
            SetupSegment(index = coloursIndex, count = appearanceRows) {
                val source = settings.colorSource(isDynamicColorSupported)
                SetupChoiceTitle(
                    title = "Colours from",
                    description = when (source) {
                        ColorSource.ALBUM_COVER -> "They follow the song that plays."
                        ColorSource.WALLPAPER -> "Inami matches the rest of your phone."
                        ColorSource.MY_COLOR -> if (settings.hasOwnAccent) "The colour you picked." else "Inami's own palette."
                    },
                )
                SetupConnectedChoice(
                    options = ColorSource.entries.filter { it != ColorSource.WALLPAPER || isDynamicColorSupported },
                    selected = source,
                    onSelect = viewModel::chooseColorSource,
                    label = {
                        when (it) {
                            ColorSource.ALBUM_COVER -> "Cover"
                            ColorSource.WALLPAPER -> "Wallpaper"
                            ColorSource.MY_COLOR -> if (settings.hasOwnAccent) "Mine" else "Inami"
                        }
                    },
                    icon = ColorSource::icon,
                )
            }
            SetupSwitchItem(
                index = vibrationsIndex,
                count = appearanceRows,
                icon = Icons.Rounded.Vibration,
                title = "Expressive vibrations",
                checked = settings.expressiveVibrationsEnabled,
                onCheckedChange = { enabled ->
                    viewModel.setExpressiveVibrations(enabled)
                    if (enabled) haptic.successPulse()
                },
            )
        }

        SetupGroupTitle("Audio & playback")
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 3,
                icon = Icons.Rounded.Shuffle,
                title = "Smart shuffle",
                description = "Shuffles by mood and energy.",
                checked = settings.smartShuffleEnabled,
                onCheckedChange = viewModel::setSmartShuffle,
            )
            SetupSegment(index = 1, count = 3) {
                SetupChoiceTitle(
                    title = "Between songs",
                    description = when (settings.songTransition) {
                        SongTransition.NONE -> "A short silence before the next song."
                        SongTransition.GAPLESS -> "The next song starts right away."
                        SongTransition.CROSSFADE -> "Songs blend into each other."
                    },
                )
                SetupConnectedChoice(
                    options = SongTransition.entries,
                    selected = settings.songTransition,
                    onSelect = viewModel::chooseTransition,
                    label = SongTransition::label,
                    icon = {
                        when (it) {
                            SongTransition.NONE -> Icons.Rounded.Pause
                            SongTransition.GAPLESS -> Icons.Rounded.Waves
                            SongTransition.CROSSFADE -> Icons.Rounded.SwapCalls
                        }
                    },
                )
            }
            SetupSwitchItem(
                index = 2,
                count = 3,
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                title = "Volume normalization",
                description = "Keeps loudness even.",
                checked = settings.volumeNormalizationEnabled,
                onCheckedChange = viewModel::setVolumeNormalization,
            )
        }
    }
}

@Composable
private fun SetupChoiceTitle(title: String, description: String) {
    val motion = InamiMotion.current
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        AnimatedContent(targetState = description, transitionSpec = motion.crossfade(), label = "setupChoice") { text ->
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
