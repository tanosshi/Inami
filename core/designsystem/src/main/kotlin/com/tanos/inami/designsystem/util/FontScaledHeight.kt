package com.tanos.inami.designsystem.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * [base] plus however much [textHeight] of text grows past 100 % font size. For bars that must keep an exact
 * height (tab strips, mini players) yet never clip their labels when the user enlarges text. Android enlarges small
 * text more than big text, so several lines are measured as lines and not as one tall letter.
 */
@Composable
@ReadOnlyComposable
fun fontScaledHeight(base: Dp, textHeight: TextUnit): Dp {
    val scale = with(LocalDensity.current) { minOf(textHeight.value, LineOfText).sp.toDp() } / minOf(textHeight.value, LineOfText).dp
    return base + textHeight.value.dp * (scale - 1f).coerceAtLeast(0f)
}

private const val LineOfText = 16f
