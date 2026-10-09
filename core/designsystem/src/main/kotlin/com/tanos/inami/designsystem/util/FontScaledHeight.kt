package com.tanos.inami.designsystem.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * [base] plus however much [textHeight] of text grows past 100 % font size. For bars that must keep an exact
 * height (tab strips, mini players) yet never clip their labels when the user enlarges text.
 */
@Composable
@ReadOnlyComposable
fun fontScaledHeight(base: Dp, textHeight: TextUnit): Dp {
    val grown = with(LocalDensity.current) { textHeight.toDp() }
    return base + (grown - textHeight.value.dp).coerceAtLeast(0.dp)
}
