package com.tanos.inami.feature.shell.settings

import androidx.compose.runtime.Composable
import com.tanos.inami.designsystem.LocalCustomFont
import com.tanos.inami.model.AppFont

internal fun appFontLabel(font: AppFont): String = when (font) {
    AppFont.AUTO -> "Automatic (Google Sans Flex)"
    AppFont.SYSTEM, AppFont.DEFAULT_SANS -> "System"
    AppFont.GOOGLE_SANS_FLEX -> "Google Sans Flex"
    AppFont.FIGTREE -> "Figtree"
    AppFont.NUNITO_SANS -> "Nunito Sans"
    AppFont.INTER -> "Inter"
    AppFont.ROBOTO -> "Roboto"
    AppFont.CUSTOM -> "Your font"
}

@Composable
internal fun appFontDisplayName(font: AppFont): String =
    if (font == AppFont.CUSTOM) LocalCustomFont.current?.name ?: appFontLabel(font) else appFontLabel(font)
