package com.tanos.inami.designsystem

import android.app.ActivityManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.blur.BlurStop
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp

/**
 * Compose 1.13 progressive blur needs Android 13, a hardware-accelerated window and enough RAM to
 * paint it every frame. Anything short of that takes Inami's flat blur instead.
 */
@Composable
fun isProgressiveBlurAvailable(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val view = LocalView.current
    if (view.isInEditMode || !view.isHardwareAccelerated) return false
    val context = LocalContext.current
    val lowRam = remember(context) {
        runCatching { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice }.getOrNull()
    }
    return lowRam != true
}

/**
 * Softens an artwork wash: progressive blur where the device can afford it, so the picture stays
 * close and sharp at the top and deepens toward the bottom; otherwise Inami's flat blur.
 */
@Composable
fun Modifier.artworkBlur(radius: Dp): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    if (!isProgressiveBlurAvailable()) return blur(radius)
    return blur {
        blurRadiusSpec = BlurRadiusSpec.verticalGradient(
            stops = listOf(
                BlurStop(fraction = 0f, radius = radius * 0.15f),
                BlurStop(fraction = 0.45f, radius = radius * 0.65f),
                BlurStop(fraction = 1f, radius = radius),
            ),
        )
    }
}
