package com.tanos.inami.feature.player.style

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.isProgressiveBlurAvailable
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.PlayerBackdrop
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlayerStyle

@Immutable
internal data class BackdropColors(
    val edges: List<Color>,
    val deep: Color,
    val accent: Color,
    /** Brightest sampled artwork colour as relative luminance (0..1), before any deepening. */
    val artLuminance: Float = 0f,
)

/**
 * The least dim, in whole percent, that keeps the player's white text at 4.5:1 and its 62% secondary ink at 3:1 over
 * blurred art of [artLuminance] under the backdrop's mid scrim stop. Blur alone never makes white art readable.
 */
internal fun readableDimFloor(artLuminance: Float): Int {
    if (artLuminance <= 0.18f) return 0
    for (percent in 0..MAX_READABLE_DIM_FLOOR) {
        val transmission = (1f - BlurMidScrim) * (1f - percent / 100f)
        val background = artLuminance * linearize(transmission)
        val secondary = linearize(SecondaryInk + (1f - SecondaryInk) * delinearize(background))
        if (contrast(1f, background) >= 4.5f && contrast(secondary, background) >= 3f) return percent
    }
    return MAX_READABLE_DIM_FLOOR
}

private fun linearize(c: Float): Float =
    if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()

private fun delinearize(l: Float): Float =
    if (l <= 0.0031308f) l * 12.92f else (1.055f * Math.pow(l.toDouble(), 1 / 2.4).toFloat() - 0.055f)

private fun contrast(a: Float, b: Float): Float = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)

private const val BlurMidScrim = 0.48f
private const val SecondaryInk = 0.62f
private const val MAX_READABLE_DIM_FLOOR = 60

@Composable
internal fun rememberBackdropColors(palette: ArtworkPalette?): BackdropColors {
    val seed = MaterialTheme.colorScheme.primary
    val spec = InamiMotion.current.slowEffects<Color>()

    @Composable
    fun animated(target: Color, label: String): Color = animateColorAsState(target, spec, label = label).value

    val target = remember(palette, seed) {
        val fallbackEdge = lerp(seed, Color.Black, 0.62f)
        val edges = palette?.edgeColors?.takeIf { it.size == 3 }?.map { Color(it).deepened(EdgeMaxLuminance) }
        BackdropColors(
            edges = edges ?: listOf(fallbackEdge, fallbackEdge, fallbackEdge),
            deep = palette?.deepColor?.let { Color(it).deepened(DeepMaxLuminance) } ?: lerp(seed, Color.Black, 0.86f),
            accent = palette?.accentColor?.let(::Color) ?: seed,
            artLuminance = palette?.edgeColors?.maxOfOrNull { Color(it).luminance() } ?: 0f,
        )
    }
    return BackdropColors(
        edges = listOf(
            animated(target.edges[0], "backdropEdgeStart"),
            animated(target.edges[1], "backdropEdgeCenter"),
            animated(target.edges[2], "backdropEdgeEnd"),
        ),
        deep = animated(target.deep, "backdropDeep"),
        accent = animated(target.accent, "backdropAccent"),
        artLuminance = target.artLuminance,
    )
}

@Composable
internal fun PlayerBackdropLayer(
    style: PlayerStyle,
    artworkUri: String?,
    colors: BackdropColors,
    focusLyrics: Boolean,
    animate: Boolean,
    heroBottom: Dp,
    modifier: Modifier = Modifier,
    running: Boolean = true,
    glassSource: LayerBackdrop? = null,
) {
    val fullBleed = style.coverStyle == com.tanos.inami.model.PlayerCoverStyle.FULL_BLEED && heroBottom > 0.dp
    val glass = style.controlStyle == PlayerControlStyle.GLASS
    val heroAlpha by animateFloatAsState(if (fullBleed && !focusLyrics) 1f else 0f, InamiMotion.current.effects(), label = "heroAlpha")
    val heroBlur by animateDpAsState(if (focusLyrics) 32.dp else 0.dp, InamiMotion.current.effects(), label = "heroBlur")
    val veil by animateFloatAsState(if (focusLyrics) 1f else 0f, InamiMotion.current.effects(), label = "lyricsVeil")
    val readableDim = if (style.backdrop == PlayerBackdrop.BLUR) maxOf(style.dimPercent, readableDimFloor(colors.artLuminance)) else style.dimPercent
    val dim by animateFloatAsState(readableDim / 100f, InamiMotion.current.effects(), label = "backdropDim")
    val veilStrength = if (style.backdrop == PlayerBackdrop.FLUID) 0.4f else 1f
    val heroFade = style.coverFadePercent / 100f
    val composeBlur = isProgressiveBlurAvailable()

    Box(modifier.fillMaxSize().graphicsLayer {}.clipToBounds().glassSource(glassSource)) {
        when (style.backdrop) {
            PlayerBackdrop.THEME -> {
                val surface = MaterialTheme.colorScheme.surface
                Box(Modifier.fillMaxSize().drawBehind { drawRect(surface) })
            }
            PlayerBackdrop.MESH -> ArtworkMeshBackdrop(
                mesh = rememberArtworkMesh(artworkUri),
                seam = if (fullBleed) heroBottom else 0.dp,
            )
            PlayerBackdrop.BLUR -> if (composeBlur) {
                ProgressiveArtworkBlurBackdrop(rememberArtworkForProgressiveBlur(artworkUri), style.blurPercent)
            } else {
                FullArtworkBlurBackdrop(rememberFullArtworkBlurImage(artworkUri, style.blurPercent))
            }
            PlayerBackdrop.FLUID -> {
                FluidArtworkBackground(
                    artworkUri = artworkUri,
                    modifier = Modifier.fillMaxSize(),
                    extraBlur = focusLyrics,
                    animate = animate,
                    running = running,
                    blurScale = fluidBlurScale(style.blurPercent),
                    fallback = { AmbientArtworkFallback(artworkUri, colors, extraBlur = focusLyrics, blurPercent = style.blurPercent) },
                )
                ContrastScrim()
            }
        }

        if (heroAlpha > 0.001f && artworkUri != null) {
            Crossfade(
                targetState = artworkUri,
                animationSpec = InamiMotion.current.slowEffects(),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .height(heroBottom)
                    .graphicsLayer {
                        alpha = heroAlpha
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .then(if (heroBlur > 0.dp) Modifier.blur(heroBlur) else Modifier)
                    .drawWithContent {
                        drawContent()
                        if (!glass) {
                            drawRect(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.36f),
                                    (120.dp.toPx() / size.height).coerceIn(0.05f, 0.5f) to Color.Transparent,
                                ),
                            )
                        }
                        drawRect(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startY = size.height * (1f - heroFade),
                                endY = size.height,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
                label = "heroCover",
            ) { uri ->
                AsyncImage(
                    model = uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        if (veil > 0.01f && style.backdrop != PlayerBackdrop.THEME) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.62f * veil * veilStrength),
                        0.35f to Color.Black.copy(alpha = 0.52f * veil * veilStrength),
                        0.70f to Color.Black.copy(alpha = 0.58f * veil * veilStrength),
                        1f to Color.Black.copy(alpha = 0.72f * veil * veilStrength),
                    ),
                ),
            )
        }
        if (dim > 0f && style.backdrop != PlayerBackdrop.THEME) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
        }
        if (glass && style.backdrop != PlayerBackdrop.THEME) {
            val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            Box(
                Modifier.align(Alignment.TopStart).fillMaxWidth().height(statusBar + TopShadowHeight).background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.42f),
                        0.5f to Color.Black.copy(alpha = 0.16f),
                        1f to Color.Transparent,
                    ),
                ),
            )
        }
    }
}

@Composable
fun PlayerBackdropSample(
    style: PlayerStyle,
    artworkUri: String?,
    palette: ArtworkPalette?,
    modifier: Modifier = Modifier,
) {
    val still = remember(style) { style.copy(controlStyle = PlayerControlStyle.MATERIAL) }
    PlayerBackdropLayer(
        style = still,
        artworkUri = artworkUri,
        colors = rememberBackdropColors(palette),
        focusLyrics = false,
        animate = false,
        heroBottom = 0.dp,
        modifier = modifier,
        running = false,
    )
}

@Composable
private fun ContrastScrim() {
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.35f),
                    0.28f to Color.Black.copy(alpha = 0.15f),
                    0.65f to Color.Black.copy(alpha = 0.40f),
                    1f to Color.Black.copy(alpha = 0.72f),
                ),
            )
            drawRect(
                Brush.radialGradient(
                    0f to Color.Transparent,
                    0.65f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.30f),
                    center = Offset(size.width * 0.5f, size.height * 0.4f),
                    radius = maxOf(size.width, size.height) * 0.8f,
                ),
            )
        },
    )
}

private val TopShadowHeight = 96.dp
private const val EdgeMaxLuminance = 0.16f
private const val DeepMaxLuminance = 0.035f
