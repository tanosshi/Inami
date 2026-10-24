package com.tanos.inami.feature.lyrics.overlay

import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomFont
import com.tanos.inami.model.FloatingLyricAnimation

data class FloatingLyricsStyle(
    val bgColor: Long?,
    val textColor: Long?,
    val font: AppFont,
    val fontSizeSp: Int,
    val cornerRadiusDp: Int,
    val paddingDp: Int,
    val lineCount: Int,
    val locked: Boolean,
    val animation: FloatingLyricAnimation,
    val opacity: Int,
    val noBackground: Boolean,
    val autoContrast: Boolean,
    val customFont: CustomFont? = null,
)

fun AppSettings.toFloatingLyricsStyle(): FloatingLyricsStyle =
    FloatingLyricsStyle(
        bgColor = floatingLyricsBgColor,
        textColor = floatingLyricsTextColor,
        font = floatingLyricsFont,
        fontSizeSp = floatingLyricsFontSizeSp,
        cornerRadiusDp = floatingLyricsCornerRadiusDp,
        paddingDp = floatingLyricsPaddingDp,
        lineCount = floatingLyricsLineCount.coerceAtLeast(1),
        locked = floatingLyricsLocked,
        animation = floatingLyricsAnimation,
        opacity = floatingLyricsOpacity,
        noBackground = floatingLyricsNoBackground,
        autoContrast = floatingLyricsAutoContrast,
        customFont = customFont.takeIf { floatingLyricsFont == AppFont.CUSTOM },
    )
