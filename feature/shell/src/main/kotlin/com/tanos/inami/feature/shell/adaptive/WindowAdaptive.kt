package com.tanos.inami.feature.shell.adaptive

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.window.core.layout.WindowWidthSizeClass

@Composable
fun isExpandedWidth(): Boolean =
    currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass == WindowWidthSizeClass.EXPANDED

@Composable
fun supportsTwoPane(): Boolean {
    val width = currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass
    return width == WindowWidthSizeClass.MEDIUM || width == WindowWidthSizeClass.EXPANDED
}
