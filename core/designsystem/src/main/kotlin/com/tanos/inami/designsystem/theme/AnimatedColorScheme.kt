package com.tanos.inami.designsystem.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.graphics.lerp
import kotlin.math.roundToInt

/**
 * Glides between schemes instead of swapping them. MaterialTheme provides its scheme through a static local,
 * so every new scheme recomposes the whole tree: progress is quantised to [Steps] so a transition costs a
 * bounded number of passes and the long tail of the easing curve costs none.
 */
@Composable
fun animateColorScheme(target: ColorScheme, durationMillis: Int): ColorScheme {
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    var fraction by remember { mutableFloatStateOf(1f) }
    val step by remember { derivedStateOf { (fraction * Steps).roundToInt() } }
    val duration by rememberUpdatedState(durationMillis)

    LaunchedEffect(target) {
        if (target === to && fraction >= 1f) return@LaunchedEffect
        from = lerp(from, to, step / Steps.toFloat())
        to = target
        fraction = if (duration > 0) 0f else 1f
        if (duration <= 0) return@LaunchedEffect
        animate(0f, 1f, animationSpec = tween(duration, easing = FastOutSlowInEasing)) { value, _ ->
            fraction = value
        }
    }

    return remember(from, to, step) {
        if (step >= Steps) to else lerp(from, to, step / Steps.toFloat())
    }
}

private const val Steps = 20

private fun lerp(from: ColorScheme, to: ColorScheme, fraction: Float): ColorScheme {
    if (from === to || fraction >= 1f) return to
    fun mix(a: Color, b: Color): Color = if (a.isUnspecified || b.isUnspecified) b else lerp(a, b, fraction)
    return to.copy(
        primary = mix(from.primary, to.primary),
        onPrimary = mix(from.onPrimary, to.onPrimary),
        primaryContainer = mix(from.primaryContainer, to.primaryContainer),
        onPrimaryContainer = mix(from.onPrimaryContainer, to.onPrimaryContainer),
        inversePrimary = mix(from.inversePrimary, to.inversePrimary),
        secondary = mix(from.secondary, to.secondary),
        onSecondary = mix(from.onSecondary, to.onSecondary),
        secondaryContainer = mix(from.secondaryContainer, to.secondaryContainer),
        onSecondaryContainer = mix(from.onSecondaryContainer, to.onSecondaryContainer),
        tertiary = mix(from.tertiary, to.tertiary),
        onTertiary = mix(from.onTertiary, to.onTertiary),
        tertiaryContainer = mix(from.tertiaryContainer, to.tertiaryContainer),
        onTertiaryContainer = mix(from.onTertiaryContainer, to.onTertiaryContainer),
        background = mix(from.background, to.background),
        onBackground = mix(from.onBackground, to.onBackground),
        surface = mix(from.surface, to.surface),
        onSurface = mix(from.onSurface, to.onSurface),
        surfaceVariant = mix(from.surfaceVariant, to.surfaceVariant),
        onSurfaceVariant = mix(from.onSurfaceVariant, to.onSurfaceVariant),
        surfaceTint = mix(from.surfaceTint, to.surfaceTint),
        inverseSurface = mix(from.inverseSurface, to.inverseSurface),
        inverseOnSurface = mix(from.inverseOnSurface, to.inverseOnSurface),
        error = mix(from.error, to.error),
        onError = mix(from.onError, to.onError),
        errorContainer = mix(from.errorContainer, to.errorContainer),
        onErrorContainer = mix(from.onErrorContainer, to.onErrorContainer),
        outline = mix(from.outline, to.outline),
        outlineVariant = mix(from.outlineVariant, to.outlineVariant),
        scrim = mix(from.scrim, to.scrim),
        surfaceBright = mix(from.surfaceBright, to.surfaceBright),
        surfaceDim = mix(from.surfaceDim, to.surfaceDim),
        surfaceContainer = mix(from.surfaceContainer, to.surfaceContainer),
        surfaceContainerHigh = mix(from.surfaceContainerHigh, to.surfaceContainerHigh),
        surfaceContainerHighest = mix(from.surfaceContainerHighest, to.surfaceContainerHighest),
        surfaceContainerLow = mix(from.surfaceContainerLow, to.surfaceContainerLow),
        surfaceContainerLowest = mix(from.surfaceContainerLowest, to.surfaceContainerLowest),
        primaryFixed = mix(from.primaryFixed, to.primaryFixed),
        primaryFixedDim = mix(from.primaryFixedDim, to.primaryFixedDim),
        onPrimaryFixed = mix(from.onPrimaryFixed, to.onPrimaryFixed),
        onPrimaryFixedVariant = mix(from.onPrimaryFixedVariant, to.onPrimaryFixedVariant),
        secondaryFixed = mix(from.secondaryFixed, to.secondaryFixed),
        secondaryFixedDim = mix(from.secondaryFixedDim, to.secondaryFixedDim),
        onSecondaryFixed = mix(from.onSecondaryFixed, to.onSecondaryFixed),
        onSecondaryFixedVariant = mix(from.onSecondaryFixedVariant, to.onSecondaryFixedVariant),
        tertiaryFixed = mix(from.tertiaryFixed, to.tertiaryFixed),
        tertiaryFixedDim = mix(from.tertiaryFixedDim, to.tertiaryFixedDim),
        onTertiaryFixed = mix(from.onTertiaryFixed, to.onTertiaryFixed),
        onTertiaryFixedVariant = mix(from.onTertiaryFixedVariant, to.onTertiaryFixedVariant),
    )
}
