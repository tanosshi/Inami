package com.tanos.inami.feature.shell.setup

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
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
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ThemeMode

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
    val materialYouIndex = if (showAmoled) 2 else 1
    val albumSyncIndex = materialYouIndex + if (isDynamicColorSupported) 1 else 0
    val vibrationsIndex = albumSyncIndex + 1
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
            if (isDynamicColorSupported) {
                SetupSwitchItem(
                    index = materialYouIndex,
                    count = appearanceRows,
                    icon = Icons.Rounded.Palette,
                    title = "Material You",
                    description = "Colours from your wallpaper.",
                    checked = settings.useDynamicColor,
                    onCheckedChange = viewModel::setMaterialYou,
                )
            }
            SetupSwitchItem(
                index = albumSyncIndex,
                count = appearanceRows,
                icon = Icons.Rounded.Album,
                title = "Sync theme to album cover",
                description = "Colours follow the playing song.",
                checked = settings.syncThemeToAlbum,
                onCheckedChange = viewModel::setSyncThemeToAlbum,
            )
            SetupSwitchItem(
                index = vibrationsIndex,
                count = appearanceRows,
                icon = Icons.Rounded.Vibration,
                title = "Expressive vibrations",
                description = "Richer haptics as you tap and swipe.",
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
                count = 4,
                icon = Icons.Rounded.Shuffle,
                title = "Smart shuffle",
                description = "Shuffles by mood and energy.",
                checked = settings.smartShuffleEnabled,
                onCheckedChange = viewModel::setSmartShuffle,
            )
            SetupSwitchItem(
                index = 1,
                count = 4,
                icon = Icons.Rounded.Waves,
                title = "Gapless playback",
                description = if (settings.crossfadeEnabled) "Turns crossfade off." else "No silence between tracks.",
                checked = settings.gaplessPlaybackEnabled,
                onCheckedChange = viewModel::setGapless,
            )
            SetupSwitchItem(
                index = 2,
                count = 4,
                icon = Icons.Rounded.SwapCalls,
                title = "Crossfade",
                description = if (settings.gaplessPlaybackEnabled) "Turns gapless off." else "Songs blend into each other.",
                checked = settings.crossfadeEnabled,
                onCheckedChange = viewModel::setCrossfade,
            )
            SetupSwitchItem(
                index = 3,
                count = 4,
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                title = "Volume normalization",
                description = "Keeps loudness even.",
                checked = settings.volumeNormalizationEnabled,
                onCheckedChange = viewModel::setVolumeNormalization,
            )
        }
    }
}
