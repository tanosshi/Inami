package com.tanos.inami.feature.shell.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp

private const val LONGEST_SIDE = 19.5f / 9f
private const val SHORTEST_PHONE = 16f / 9f
private val PhoneMaxWidth = 600.dp
private val ShortestSide = 360.dp

/** The size previews lay the player out at before they scale it down. */
@Composable
internal fun playerReferenceSize(): DpSize {
    val configuration = LocalConfiguration.current
    val width = configuration.screenWidthDp
    val height = configuration.screenHeightDp
    return remember(width, height) { playerFrameSize(DpSize(width.dp, height.dp)) }
}

/**
 * The window, held to the shape of a device. A narrow window is a phone held upright, also as half of a split screen
 * or as a floating window. A wide one keeps its own shape, up to that of a phone on its side.
 */
internal fun playerFrameSize(window: DpSize): DpSize {
    val width = window.width.coerceAtLeast(ShortestSide)
    val height = window.height.coerceAtLeast(ShortestSide)
    return when {
        width < PhoneMaxWidth -> DpSize(width, height.coerceIn(width * SHORTEST_PHONE, width * LONGEST_SIDE))
        width > height -> DpSize(width.coerceAtMost(height * LONGEST_SIDE), height)
        else -> DpSize(width, height.coerceAtMost(width * LONGEST_SIDE))
    }
}

internal val DpSize.isLandscape: Boolean get() = width > height
