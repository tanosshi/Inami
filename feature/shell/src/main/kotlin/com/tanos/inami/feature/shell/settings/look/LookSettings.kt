package com.tanos.inami.feature.shell.settings.look

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.isDynamicColorSupported
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.AccentPaletteGrid
import com.tanos.inami.feature.shell.settings.LookAndFeelSettingsContent
import com.tanos.inami.feature.shell.settings.PluginThemesViewModel
import com.tanos.inami.feature.shell.settings.RunningTasksSettings
import com.tanos.inami.feature.shell.settings.SettingsChoiceCard
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.ThemeModeSelector
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ColorSource
import com.tanos.inami.model.CoverTint
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.colorSource
import com.tanos.inami.model.coverTint
import com.tanos.inami.model.restingColorSource

internal const val COLOURS_FROM_TITLE = "Colours from"
internal const val COVER_TINT_TITLE = "Cover-tinted backgrounds"

@Composable
internal fun LookSettings(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    plugins: PluginThemesViewModel = hiltViewModel(),
) {
    val pluginThemes by plugins.themes.collectAsStateWithLifecycle()
    val source = settings.colorSource(isDynamicColorSupported)

    SettingsPlainItem { LookPreviewStrip() }

    SettingsSubheader(stringResource(R.string.settings_colours))
    ThemeModeSelector(selected = settings.themeMode, onSelect = viewModel::setThemeMode)
    SwitchRow(
        title = stringResource(R.string.shell_amoled_dark),
        subtitle = if (settings.themeMode == ThemeMode.LIGHT) stringResource(R.string.settings_kept_for_when_inami_is_dark) else stringResource(R.string.settings_true_black_whenever_inami_is_dark),
        checked = settings.amoledDark,
        onCheckedChange = viewModel::setAmoledDark,
    )
    SettingsChoiceCard(
        title = COLOURS_FROM_TITLE,
        subtitle = when {
            source == ColorSource.ALBUM_COVER -> stringResource(R.string.settings_inami_takes_the_colours_of_the_song)
            source == ColorSource.WALLPAPER -> stringResource(R.string.settings_inami_matches_the_rest_of_your_phone)
            isDynamicColorSupported -> stringResource(R.string.settings_one_colour_you_pick_and_it_stays)
            else -> stringResource(R.string.settings_one_colour_you_pick_and_it_stays_2)
        },
        options = ColorSource.entries,
        selected = source,
        onSelect = viewModel::setColorSource,
        label = ColorSource::label,
        optionIcon = ColorSource::icon,
        disabledReason = { if (it == ColorSource.WALLPAPER && !isDynamicColorSupported) "needs Android 12" else null },
    )
    SettingsRevealedRows(source == ColorSource.ALBUM_COVER) {
        SettingsChoiceCard(
            title = COVER_TINT_TITLE,
            subtitle = when (settings.coverTint) {
                CoverTint.OFF -> stringResource(R.string.settings_backgrounds_stay_plain_only_buttons_and)
                CoverTint.APP -> stringResource(R.string.settings_backgrounds_take_a_faint_wash_of_the)
                CoverTint.APP_AND_PLAYER -> stringResource(R.string.settings_backgrounds_take_a_faint_wash_of_the_2)
            },
            options = CoverTint.entries,
            selected = settings.coverTint,
            onSelect = viewModel::setCoverTint,
            label = { tint ->
                when (tint) {
                    CoverTint.OFF -> "Off"
                    CoverTint.APP -> "App"
                    CoverTint.APP_AND_PLAYER -> "App and player"
                }
            },
        )
    }
    AccentPaletteGrid(
        source = source,
        restingSource = settings.restingColorSource(isDynamicColorSupported),
        selectedPreset = settings.themePresetId,
        customSeed = settings.customSeedColor,
        onSelectPreset = viewModel::setThemePreset,
        onCustomSeedChange = viewModel::setCustomSeedColor,
        onSelectWallpaper = { viewModel.setRestingColorSource(ColorSource.WALLPAPER) },
        pluginThemes = pluginThemes,
        onSelectPluginTheme = plugins::apply,
    )

    LookAndFeelSettingsContent(settings, viewModel)
    RunningTasksSettings(settings, viewModel)
}

internal val ColorSource.label: String
    get() = when (this) {
        ColorSource.ALBUM_COVER -> "Cover"
        ColorSource.WALLPAPER -> "Wallpaper"
        ColorSource.MY_COLOR -> "My colour"
    }

internal val ColorSource.icon
    get() = when (this) {
        ColorSource.ALBUM_COVER -> Icons.Rounded.Album
        ColorSource.WALLPAPER -> Icons.Rounded.Wallpaper
        ColorSource.MY_COLOR -> Icons.Rounded.Palette
    }
