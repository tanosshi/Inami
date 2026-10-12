package com.tanos.inami.feature.shell.uipresets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.UiPreset

/** System bar icons are left to the sheet window so closing it restores them. */
@Composable
internal fun VendorPlayerTheme(settings: AppSettings, content: @Composable () -> Unit) {
    if (settings.uiPreset == UiPreset.DEFAULT) {
        content()
        return
    }
    val themed = remember(settings) { settings.withVendorPlayerTheme() }
    InamiTheme(settings = themed, applySystemBarIcons = false, content = content)
}

private fun AppSettings.withVendorPlayerTheme(): AppSettings {
    val (preset, font) = when (uiPreset) {
        UiPreset.SPOTIFY -> ThemePresetId.SPOTIFY_REPLICA to AppFont.SPOTIFY_CIRCULAR
        UiPreset.YOUTUBE_MUSIC -> ThemePresetId.YOUTUBE_MUSIC to AppFont.YOUTUBE_ROBOTO
        UiPreset.SAMSUNG_MUSIC -> ThemePresetId.SAMSUNG_MUSIC to AppFont.SAMSUNG_SANS
        UiPreset.DEFAULT -> return this
    }
    return copy(
        themePresetId = preset,
        themeMode = ThemeMode.DARK,
        useDynamicColor = false,
        customSeedColor = null,
        amoledDark = false,
        appFont = if (appFont == AppFont.AUTO) font else appFont,
    )
}
