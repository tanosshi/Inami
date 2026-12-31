package com.tanos.inami.feature.library.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.model.HomeStyle

/** Whether the whole page, up to the status bar, stands in one colour. The shell draws that colour under its bar and pages. */
val HomeStyle.coloursPage: Boolean
    get() = this == HomeStyle.SENTENCE

/** The theme with a coloured page under everything, for Home and the bar above it. */
@Composable
fun HomePageTheme(coloured: Boolean, content: @Composable () -> Unit) {
    val strength by animateFloatAsState(if (coloured) 1f else 0f, InamiMotion.current.effects(), label = "homePageColour")
    val base = MaterialTheme.colorScheme
    val scheme = if (strength == 0f) base else remember(base, strength) { homePageScheme(base, strength) }
    val baseContent = LocalContentColor.current
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalContentColor provides if (strength == 0f) baseContent else scheme.onSurface, content = content)
    }
}

/** What the shell draws under Home. Someone who asked for a black page gets a black page. */
fun homePageColour(base: ColorScheme): Color = if (base.surface == Color.Black) base.surface else base.primaryContainer

/** The page takes the primary container; what stood out on the plain page still has to stand out on this one. */
internal fun homePageScheme(base: ColorScheme, strength: Float = 1f): ColorScheme {
    if (base.surface == Color.Black) return base
    val page = homePageColour(base)
    val ink = base.onPrimaryContainer
    val far = base.surfaceContainerLowest.takeIf { contrast(ink, it) >= ReadableContrast }
        ?: if (ink.luminance() > 0.5f) Color.Black else Color.White
    fun Color.to(target: Color) = lerp(this, target, strength.coerceIn(0f, 1f))
    fun raised(amount: Float) = lerp(page, far, amount)
    val accented = contrast(base.primary, page) >= VisibleContrast
    return base.copy(
        background = base.background.to(page),
        onBackground = base.onBackground.to(ink),
        surface = base.surface.to(page),
        onSurface = base.onSurface.to(ink),
        surfaceVariant = base.surfaceVariant.to(raised(0.5f)),
        onSurfaceVariant = base.onSurfaceVariant.to(lerp(ink, page, 0.12f)),
        surfaceBright = base.surfaceBright.to(page),
        surfaceDim = base.surfaceDim.to(page),
        surfaceContainerLowest = base.surfaceContainerLowest.to(far),
        surfaceContainerLow = base.surfaceContainerLow.to(raised(0.4f)),
        surfaceContainer = base.surfaceContainer.to(raised(0.5f)),
        surfaceContainerHigh = base.surfaceContainerHigh.to(raised(0.6f)),
        surfaceContainerHighest = base.surfaceContainerHighest.to(raised(0.7f)),
        primary = base.primary.to(if (accented) base.primary else ink),
        onPrimary = base.onPrimary.to(if (accented) base.onPrimary else page),
        primaryContainer = page.to(raised(0.85f)),
        secondaryContainer = base.secondaryContainer.to(raised(0.6f)),
        onSecondaryContainer = base.onSecondaryContainer.to(ink),
        outline = base.outline.to(lerp(ink, page, 0.4f)),
        outlineVariant = base.outlineVariant.to(lerp(ink, page, 0.72f)),
    )
}

internal fun contrast(a: Color, b: Color): Float {
    val first = a.luminance()
    val second = b.luminance()
    return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
}

private const val ReadableContrast = 4.5f
private const val VisibleContrast = 3f
