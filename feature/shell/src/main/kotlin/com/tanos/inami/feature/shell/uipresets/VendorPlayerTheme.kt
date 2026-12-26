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
        com.tanos.inami.designsystem.component.UntintedSurfaces(content)
        return
    }
    val themed = remember(settings) { settings.withVendorPlayerTheme() }
    InamiTheme(settings = themed, applySystemBarIcons = false, content = content)
}

private fun AppSettings.withVendorPlayerTheme(): AppSettings {
    val (preset, font) = when (uiPreset) {
        UiPreset.CLASSIC -> ThemePresetId.CLASSIC to AppFont.ROBOTO
        UiPreset.DISCOD -> ThemePresetId.DISCOD to AppFont.INTER
        UiPreset.DEFAULT -> return this
    }
    return copy(
        themePresetId = preset,
        themeMode = if (uiPreset == UiPreset.CLASSIC) ThemeMode.DARK else themeMode,
        useDynamicColor = false,
        customSeedColor = null,
        amoledDark = false,
        appFont = if (appFont == AppFont.AUTO) font else appFont,
    )
}
