package com.tanos.inami.feature.lyrics.overlay

import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AppSettings

data class FloatingLyricsStyle(
    val bgColor: Long?,
    val textColor: Long?,
    val font: AppFont,
    val fontSizeSp: Int,
    val cornerRadiusDp: Int,
    val paddingDp: Int,
    val lineCount: Int,
    val locked: Boolean,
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
    )
