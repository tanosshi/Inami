package com.tanos.inami.feature.profile.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.ArtworkImage

enum class LastFmStage { CONNECT, OPENING, APPROVE, VERIFY, ACCOUNT, ERROR }

private enum class HeroContent { CONNECT, BROWSER, LOADING, AVATAR, ERROR }

/**
 * The one shape that travels through the whole Last.fm flow: it morphs between expressive shapes per step and
 * ends up framing the account's avatar, so connecting reads as a single continuous gesture.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LastFmHero(
    stage: LastFmStage,
    avatarUrl: String?,
    busy: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val polygon = stage.polygon()
    var from by remember { mutableStateOf(polygon) }
    var to by remember { mutableStateOf(polygon) }
    val progress = remember { Animatable(1f) }
    val morphs = remember { HashMap<Pair<RoundedPolygon, RoundedPolygon>, Morph>() }

    LaunchedEffect(polygon) {
        if (polygon === to) return@LaunchedEffect
        from = to
        to = polygon
        if (motion.enabled) {
            progress.snapTo(0f)
            progress.animateTo(1f, motion.spatial())
        } else {
            progress.snapTo(1f)
        }
    }

    val size by animateDpAsState(stage.heroSize(), motion.spatial(), label = "lastFmHeroSize")
    val container by animateColorAsState(
        targetValue = when (stage) {
            LastFmStage.CONNECT -> colors.primaryContainer
            LastFmStage.OPENING -> colors.secondaryContainer
            LastFmStage.APPROVE -> colors.tertiaryContainer
            LastFmStage.VERIFY, LastFmStage.ACCOUNT -> colors.surfaceContainerHighest
            LastFmStage.ERROR -> colors.errorContainer
        },
        animationSpec = motion.effects(),
        label = "lastFmHeroColor",
    )
    val content = when {
        stage == LastFmStage.ERROR -> HeroContent.ERROR
        busy || stage == LastFmStage.OPENING -> HeroContent.LOADING
        stage == LastFmStage.VERIFY || stage == LastFmStage.ACCOUNT -> HeroContent.AVATAR
        stage == LastFmStage.APPROVE -> HeroContent.BROWSER
        else -> HeroContent.CONNECT
    }
    val onContainer = when (stage) {
        LastFmStage.CONNECT -> colors.onPrimaryContainer
        LastFmStage.OPENING -> colors.onSecondaryContainer
        LastFmStage.APPROVE -> colors.onTertiaryContainer
        LastFmStage.ERROR -> colors.onErrorContainer
        else -> colors.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val morph = morphs.getOrPut(from to to) { Morph(from, to) }
                shape = MorphShape(morph, progress.value.coerceIn(0f, 1f))
                clip = true
            }
            .background(container)
            .semantics { contentDescription = stage.description() },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = content,
            transitionSpec = {
                (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.8f)) togetherWith
                    (fadeOut(motion.fastEffects()) + scaleOut(motion.fastEffects(), targetScale = 0.9f))
            },
            contentAlignment = Alignment.Center,
            label = "lastFmHeroContent",
        ) { kind ->
            when (kind) {
                HeroContent.AVATAR -> ArtworkImage(
                    model = avatarUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    shape = RectangleShape,
                    requestSizePx = AVATAR_REQUEST_PX,
                    fallbackIcon = { HeroIcon(Icons.Rounded.Person, onContainer, size * 0.45f) },
                )
                HeroContent.LOADING -> LoadingIndicator(modifier = Modifier.size(size * 0.5f), color = onContainer)
                HeroContent.BROWSER -> HeroIcon(Icons.Rounded.OpenInBrowser, onContainer, size * 0.36f)
                HeroContent.ERROR -> HeroIcon(Icons.Rounded.ErrorOutline, onContainer, size * 0.36f)
                HeroContent.CONNECT -> HeroIcon(Icons.Rounded.GraphicEq, onContainer, size * 0.4f)
            }
        }
    }
}

@Composable
private fun HeroIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, size: Dp) {
    Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(size))
}

private fun LastFmStage.polygon(): RoundedPolygon = when (this) {
    LastFmStage.CONNECT -> MaterialShapes.Cookie9Sided
    LastFmStage.OPENING -> MaterialShapes.SoftBurst
    LastFmStage.APPROVE -> MaterialShapes.Clover8Leaf
    LastFmStage.VERIFY, LastFmStage.ACCOUNT -> MaterialShapes.Cookie12Sided
    LastFmStage.ERROR -> MaterialShapes.Cookie6Sided
}

private fun LastFmStage.heroSize(): Dp = when (this) {
    LastFmStage.VERIFY -> 176.dp
    LastFmStage.ACCOUNT -> 128.dp
    else -> 148.dp
}

private fun LastFmStage.description(): String = when (this) {
    LastFmStage.CONNECT -> "Last.fm"
    LastFmStage.OPENING -> "Opening Last.fm"
    LastFmStage.APPROVE -> "Waiting for approval in your browser"
    LastFmStage.VERIFY, LastFmStage.ACCOUNT -> "Last.fm profile picture"
    LastFmStage.ERROR -> "Connection problem"
}

private class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        val cubics = morph.asCubics(progress)
        cubics.firstOrNull()?.let { path.moveTo(it.anchor0X * size.width, it.anchor0Y * size.height) }
        cubics.forEach { cubic ->
            path.cubicTo(
                cubic.control0X * size.width,
                cubic.control0Y * size.height,
                cubic.control1X * size.width,
                cubic.control1Y * size.height,
                cubic.anchor1X * size.width,
                cubic.anchor1Y * size.height,
            )
        }
        path.close()
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean = other is MorphShape && other.morph === morph && other.progress == progress

    override fun hashCode(): Int = 31 * morph.hashCode() + progress.hashCode()
}

private const val AVATAR_REQUEST_PX = 512
