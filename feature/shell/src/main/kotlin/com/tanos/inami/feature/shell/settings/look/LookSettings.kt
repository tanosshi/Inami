package com.tanos.inami.feature.shell.settings.look

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.isDynamicColorSupported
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

    SettingsSubheader("Colours")
    ThemeModeSelector(selected = settings.themeMode, onSelect = viewModel::setThemeMode)
    SwitchRow(
        title = "AMOLED dark",
        subtitle = if (settings.themeMode == ThemeMode.LIGHT) "Kept for when Inami is dark" else "True black whenever Inami is dark",
        checked = settings.amoledDark,
        onCheckedChange = viewModel::setAmoledDark,
    )
    SettingsChoiceCard(
        title = COLOURS_FROM_TITLE,
        subtitle = when {
            source == ColorSource.ALBUM_COVER -> "Inami takes the colours of the song that plays"
            source == ColorSource.WALLPAPER -> "Inami matches the rest of your phone"
            isDynamicColorSupported -> "One colour you pick, and it stays"
            else -> "One colour you pick, and it stays. Wallpaper colours need Android 12."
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
                CoverTint.OFF -> "Backgrounds stay plain, only buttons and accents take the colour"
                CoverTint.APP -> "Backgrounds take a faint wash of the cover, the player keeps its own"
                CoverTint.APP_AND_PLAYER -> "Backgrounds take a faint wash of the cover, the player too"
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
