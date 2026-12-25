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
import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.isDynamicColorSupported
import com.tanos.inami.feature.shell.R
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
        title = stringResource(R.string.setup_make_it_feel_like_yours),
        subtitle = stringResource(R.string.setup_changes_show_right_away_everything_here),
        modifier = modifier,
    ) {
        SetupGroupTitle(stringResource(R.string.setup_appearance_theme))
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
                    title = stringResource(R.string.shell_amoled_dark),
                    description = stringResource(R.string.setup_pure_black_backgrounds),
                    checked = settings.amoledDark,
                    onCheckedChange = viewModel::setAmoledDark,
                )
            }
            SetupSegment(index = coloursIndex, count = appearanceRows) {
                val source = settings.colorSource(isDynamicColorSupported)
                SetupChoiceTitle(
                    title = stringResource(R.string.setup_colours_from),
                    description = when (source) {
                        ColorSource.ALBUM_COVER -> stringResource(R.string.setup_they_follow_the_song_that_plays)
                        ColorSource.WALLPAPER -> stringResource(R.string.setup_inami_matches_the_rest_of_your_phone)
                        ColorSource.MY_COLOR -> if (settings.hasOwnAccent) stringResource(R.string.setup_the_colour_you_picked) else stringResource(R.string.setup_inamis_own_palette)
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
                title = stringResource(R.string.setup_expressive_vibrations),
                checked = settings.expressiveVibrationsEnabled,
                onCheckedChange = { enabled ->
                    viewModel.setExpressiveVibrations(enabled)
                    if (enabled) haptic.successPulse()
                },
            )
        }

        SetupGroupTitle(stringResource(R.string.setup_audio_playback))
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 3,
                icon = Icons.Rounded.Shuffle,
                title = stringResource(R.string.shell_smart_shuffle),
                description = stringResource(R.string.setup_shuffles_by_mood_and_energy),
                checked = settings.smartShuffleEnabled,
                onCheckedChange = viewModel::setSmartShuffle,
            )
            SetupSegment(index = 1, count = 3) {
                SetupChoiceTitle(
                    title = stringResource(R.string.shell_between_songs),
                    description = when (settings.songTransition) {
                        SongTransition.NONE -> stringResource(R.string.setup_a_short_silence_before_the_next_song)
                        SongTransition.GAPLESS -> stringResource(R.string.setup_the_next_song_starts_right_away)
                        SongTransition.CROSSFADE -> stringResource(R.string.setup_songs_blend_into_each_other)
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
                title = stringResource(R.string.shell_volume_normalization),
                description = stringResource(R.string.setup_keeps_loudness_even),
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
