package com.tanos.inami.designsystem.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.IconToggleButtonShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.CornerSettings
import kotlin.math.roundToInt

/** Every corner of the app, worked out once from what the person set and what the theme brings. */
@Immutable
class InamiCorners internal constructor(private val settings: CornerSettings, private val theme: Shapes) {

    fun radius(part: CornerPart): Dp = settings.radius(part)?.dp ?: themeShape(part)?.radius() ?: part.standard.dp

    fun shape(part: CornerPart): CornerBasedShape {
        val chosen = settings.radius(part) ?: return themeShape(part) ?: part.shapeOf(part.standard)
        return part.shapeOf(chosen)
    }

    /** [standard] is what a place of its own size has while nobody chose a corner for [part]. */
    fun radius(part: CornerPart, standard: Dp): Dp = settings.radius(part)?.dp ?: standard

    /** A corner that is [standard] in the standard look and keeps its size next to the other cards. */
    fun card(standard: Dp): Dp {
        val chosen = settings.radius(CornerPart.CARD) ?: return standard
        return (standard * (chosen / CornerPart.CARD.standard.toFloat())).coerceAtMost(CornerSettings.LARGEST.dp)
    }

    /** Between two rows of a group while one of them is held down: tight corners open, wide ones close. */
    fun pressedRow(standard: Dp): Dp {
        val inner = settings.radius(CornerPart.GROUP_INNER)?.dp ?: return standard
        return if (inner < 12.dp) inner + 8.dp else inner - 8.dp
    }

    /** The app's own cards and panels, in Material's sizes. */
    val cards: Shapes = settings.radius(CornerPart.CARD)
        ?.let { chosen -> InamiShapes.Default.scaled(chosen / CornerPart.CARD.standard.toFloat()) }
        ?: theme

    /** What Material's own components read. */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    internal val material: Shapes = if (settings.isStandard) {
        theme
    } else {
        Shapes(
            extraSmall = shape(CornerPart.FIELD),
            small = shape(CornerPart.CHIP),
            medium = cards.medium,
            large = shape(CornerPart.FLOATING_BUTTON),
            extraLarge = shape(CornerPart.DIALOG),
            largeIncreased = cards.largeIncreased,
            extraLargeIncreased = cards.extraLargeIncreased,
            extraExtraLarge = cards.extraExtraLarge,
        ).also { shapes ->
            if (hasRoundButtons) return@also
            val button = shape(CornerPart.BUTTON)
            val pressed = RoundedCornerShape(pressedButton)
            val checked = RoundedCornerShape(checkedButton)
            MaterialShapeDefaults.fill(
                shapes,
                ButtonShapes(button, pressed),
                ToggleButtonShapes(button, pressed, checked),
                IconButtonShapes(button, pressed),
                IconToggleButtonShapes(button, pressed, checked),
            )
        }
    }

    /** Material's own button shapes are right as they are while buttons are pills. */
    internal val hasRoundButtons: Boolean get() = radius(CornerPart.BUTTON) >= CornerPart.BUTTON.largest.dp

    internal val pressedButton: Dp
        get() = radius(CornerPart.BUTTON).let { if (it < 12.dp) it + 8.dp else 8.dp }

    /** Square buttons stay square when they are chosen, their colour tells; all others change shape too. */
    internal val checkedButton: Dp
        get() = radius(CornerPart.BUTTON).let { if (it == 0.dp || it >= 12.dp) minOf(it, 8.dp) else it + 8.dp }

    private fun themeShape(part: CornerPart): CornerBasedShape? = when (part) {
        CornerPart.LIST_COVER, CornerPart.MINI_PLAYER_COVER -> theme.medium
        CornerPart.GRID_COVER, CornerPart.CARD, CornerPart.FLOATING_BUTTON, CornerPart.MENU -> theme.large
        CornerPart.PAGE_COVER, CornerPart.SHEET, CornerPart.DIALOG -> theme.extraLarge
        CornerPart.CHIP -> theme.small
        CornerPart.FIELD, CornerPart.MESSAGE -> theme.extraSmall
        else -> null
    }

    override fun equals(other: Any?): Boolean = other is InamiCorners && other.settings == settings && other.theme === theme

    override fun hashCode(): Int = 31 * settings.hashCode() + theme.hashCode()
}

val LocalInamiCorners = staticCompositionLocalOf { InamiCorners(CornerSettings(), InamiShapes.Default) }

/** Draws [content] with [settings] instead of the corners the app has right now. */
@Composable
fun CornersPreview(settings: CornerSettings, content: @Composable () -> Unit) {
    val theme = LocalThemePreset.current.shapes
    val corners = remember(settings, theme) { InamiCorners(settings, theme) }
    CompositionLocalProvider(LocalInamiCorners provides corners) {
        MaterialTheme(shapes = corners.material, content = content)
    }
}

/** What [part] has in the theme of right now while nobody changes a corner. */
@Composable
fun standardCorner(part: CornerPart): Dp {
    val theme = LocalThemePreset.current.shapes
    return remember(theme) { InamiCorners(CornerSettings(), theme) }.radius(part)
}

/** [target], reached on a spring whenever it changes. With [follow] it is taken as it is, as under a moving finger. */
@Composable
fun rememberMorphingCorners(target: CornerSettings, follow: Boolean): CornerSettings {
    val theme = LocalThemePreset.current.shapes
    val spec = InamiMotion.current.spatial<Float>()
    var shown by remember { mutableStateOf(target) }
    LaunchedEffect(target, follow, theme) {
        if (follow || shown == target) {
            shown = target
            return@LaunchedEffect
        }
        val start = InamiCorners(shown, theme)
        val end = InamiCorners(target, theme)
        Animatable(0f).animateTo(1f, spec) {
            shown = CornerSettings(
                own = CornerPart.entries.associateWith { part ->
                    lerp(start.radius(part), end.radius(part), value).value.roundToInt().coerceIn(0, part.largest)
                },
            )
        }
        shown = target
    }
    return if (follow) target else shown
}

/** Shapes for the app's own cards, panels and tiles; `MaterialTheme.shapes` belongs to Material's components. */
val cardShapes: Shapes
    @Composable @ReadOnlyComposable get() = LocalInamiCorners.current.cards

/** For round things that aren't buttons: badges, markers and the circles behind icons. */
val badgeShape: CornerBasedShape
    @Composable @ReadOnlyComposable get() = LocalInamiCorners.current.shape(CornerPart.BADGE)

@Composable
@ReadOnlyComposable
fun partShape(part: CornerPart): CornerBasedShape = LocalInamiCorners.current.shape(part)

@Composable
@ReadOnlyComposable
fun partShape(part: CornerPart, standard: Dp): RoundedCornerShape = RoundedCornerShape(partCorner(part, standard))

@Composable
@ReadOnlyComposable
fun partTopShape(part: CornerPart): RoundedCornerShape = partCorner(part).let { RoundedCornerShape(topStart = it, topEnd = it) }

@Composable
@ReadOnlyComposable
fun partTopShape(part: CornerPart, standard: Dp): RoundedCornerShape =
    partCorner(part, standard).let { RoundedCornerShape(topStart = it, topEnd = it) }

@Composable
@ReadOnlyComposable
fun partCorner(part: CornerPart): Dp = LocalInamiCorners.current.radius(part)

@Composable
@ReadOnlyComposable
fun partCorner(part: CornerPart, standard: Dp): Dp = LocalInamiCorners.current.radius(part, standard)

/** [standard] is the corner of the standard look; it moves with the cards. */
@Composable
@ReadOnlyComposable
fun cardCorner(standard: Dp): Dp = LocalInamiCorners.current.card(standard)

@Composable
@ReadOnlyComposable
fun cardShape(corner: Dp): RoundedCornerShape = RoundedCornerShape(cardCorner(corner))

@Composable
@ReadOnlyComposable
fun cardShape(topStart: Dp = 0.dp, topEnd: Dp = 0.dp, bottomEnd: Dp = 0.dp, bottomStart: Dp = 0.dp): RoundedCornerShape =
    RoundedCornerShape(cardCorner(topStart), cardCorner(topEnd), cardCorner(bottomEnd), cardCorner(bottomStart))

/** The outer corner of a group of connected rows. */
@Composable
@ReadOnlyComposable
fun groupOuterCorner(standard: Dp = 28.dp): Dp = partCorner(CornerPart.GROUP, standard)

/** The corner between two connected rows, wider while [pressed]. */
@Composable
@ReadOnlyComposable
fun groupInnerCorner(pressed: Boolean = false, standard: Dp = 6.dp, pressedStandard: Dp = 20.dp): Dp {
    val corners = LocalInamiCorners.current
    return if (pressed) corners.pressedRow(pressedStandard) else corners.radius(CornerPart.GROUP_INNER, standard)
}

/** One row of a connected group. [inner] is the corner towards its neighbours; a spring may carry it below zero. */
@Composable
@ReadOnlyComposable
fun groupRowShape(first: Boolean, last: Boolean, inner: Dp = groupInnerCorner(), outer: Dp = groupOuterCorner()): RoundedCornerShape {
    val between = inner.coerceAtLeast(0.dp)
    val top = if (first) outer else between
    val bottom = if (last) outer else between
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** This card as one of two that belong together: a little sharper on the side of the other one, never rounder. */
@Composable
@ReadOnlyComposable
fun CornerBasedShape.joined(above: Boolean = false, below: Boolean = false): CornerBasedShape {
    val inner = CornerSize(minOf(groupInnerCorner(standard = 12.dp), radius()))
    val top = copy(topStart = if (above) inner else topStart, topEnd = if (above) inner else topEnd)
    return if (below) top.copy(bottomStart = inner, bottomEnd = inner) else top
}

private fun CornerPart.shapeOf(radius: Int): CornerBasedShape =
    if (pill && radius >= largest) CircleShape else RoundedCornerShape(radius.dp)

private fun CornerBasedShape.radius(): Dp = topStart.toPx(LargeSide, Density(1f)).dp

private fun Shapes.scaled(factor: Float): Shapes {
    fun CornerBasedShape.scaled(): CornerBasedShape = RoundedCornerShape((radius() * factor).coerceAtMost(CornerSettings.LARGEST.dp))
    return Shapes(
        extraSmall = extraSmall.scaled(),
        small = small.scaled(),
        medium = medium.scaled(),
        large = large.scaled(),
        extraLarge = extraLarge.scaled(),
        largeIncreased = largeIncreased.scaled(),
        extraLargeIncreased = extraLargeIncreased.scaled(),
        extraExtraLarge = extraExtraLarge.scaled(),
    )
}

private val LargeSide = Size(1_000f, 1_000f)
