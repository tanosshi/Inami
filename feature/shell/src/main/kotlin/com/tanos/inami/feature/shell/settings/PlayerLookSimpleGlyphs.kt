package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.player.style.PlayerBackdropSample
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.PlayerCoverShape
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.model.ProgressBarStyle


@Composable
internal fun CoverMini(
    edge: Boolean,
    artworkUri: String?,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val screenHeight = maxHeight
        val screenWidth = maxHeight * 0.62f
        Box(
            modifier = Modifier
                .height(screenHeight)
                .width(screenWidth)
                .clip(RoundedCornerShape(screenWidth * 0.22f))
                .background(colors.surfaceContainerLowest),
        ) {
            if (edge) {
                ArtworkImage(
                    model = artworkUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(screenWidth * 0.22f),
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(screenWidth * 0.14f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ArtworkImage(
                        model = artworkUri,
                        contentDescription = null,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                        shape = RoundedCornerShape(screenWidth * 0.09f),
                    )
                    Spacer(Modifier.height(screenWidth * 0.1f))
                    MiniLine(width = 0.9f, color = colors.onSurfaceVariant)
                    Spacer(Modifier.height(screenWidth * 0.07f))
                    MiniLine(width = 0.55f, color = colors.onSurfaceVariant.copy(alpha = 0.6f))
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = screenWidth * 0.14f)
                    .size(width = screenWidth * 0.38f, height = screenHeight * 0.06f)
                    .clip(CircleShape)
                    .background(if (edge) colors.primary else colors.secondary),
            )
        }
    }
}

@Composable
private fun MiniLine(
    width: Float,
    color: Color,
    height: androidx.compose.ui.unit.Dp = 2.dp,
) {
    Box(
        Modifier
            .fillMaxWidth(width)
            .height(height)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.45f)),
    )
}

@Composable
internal fun ShapeMini(
    shape: PlayerCoverShape,
    artworkUri: String?,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val corner = when (shape) {
        PlayerCoverShape.ROUNDED -> RoundedCornerShape(24)
        PlayerCoverShape.SQUARE -> RoundedCornerShape(4)
        PlayerCoverShape.CIRCLE -> CircleShape
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        ArtworkImage(
            model = artworkUri,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            shape = corner,
        )
    }
}

@Composable
internal fun BackdropMini(
    style: PlayerStyle,
    artworkUri: String?,
    palette: ArtworkPalette?,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    Box(
        modifier
            .clip(CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    ) {
        PlayerBackdropSample(style = style, artworkUri = artworkUri, palette = palette, modifier = Modifier.fillMaxSize())
    }
}

@Composable
internal fun SeekMini(
    style: ProgressBarStyle,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val y = size.height / 2f
        val track = colors.onSurface.copy(alpha = 0.22f)
        val fill = colors.primary
        when (style) {
            ProgressBarStyle.WAVY -> {
                val stroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                val wave = size.height * 0.28f
                val path = Path().apply {
                    moveTo(0f, y)
                    quadraticTo(size.width * 0.14f, y - wave, size.width * 0.28f, y)
                    quadraticTo(size.width * 0.42f, y + wave, size.width * 0.56f, y)
                    quadraticTo(size.width * 0.7f, y - wave, size.width * 0.84f, y)
                    quadraticTo(size.width * 0.94f, y + wave * 0.8f, size.width, y)
                }
                drawLine(track, Offset(0f, y), Offset(size.width, y), 2.dp.toPx(), StrokeCap.Round)
                drawPath(path, fill, style = stroke)
            }

            ProgressBarStyle.SLIM -> {
                drawLine(track, Offset(0f, y), Offset(size.width, y), 2.dp.toPx(), StrokeCap.Round)
                drawLine(fill, Offset(0f, y), Offset(size.width * 0.46f, y), 2.dp.toPx(), StrokeCap.Round)
            }

            ProgressBarStyle.ROUNDED -> {
                val line = 4.dp.toPx()
                val x = size.width * 0.46f
                drawLine(track, Offset(0f, y), Offset(size.width, y), line, StrokeCap.Round)
                drawLine(fill, Offset(0f, y), Offset(x, y), line, StrokeCap.Round)
                drawCircle(fill, 5.dp.toPx(), Offset(x, y))
            }

            ProgressBarStyle.FLAT -> {
                val line = 4.dp.toPx()
                drawLine(track, Offset(0f, y), Offset(size.width, y), line, StrokeCap.Butt)
                drawLine(fill, Offset(0f, y), Offset(size.width * 0.46f, y), line, StrokeCap.Butt)
            }

            ProgressBarStyle.SEGMENTED -> {
                val count = 5
                val gap = 3.dp.toPx()
                val height = 5.dp.toPx()
                val segment = (size.width - gap * (count - 1)) / count
                repeat(count) { index ->
                    drawRoundRect(
                        color = if (index < 2) fill else track,
                        topLeft = Offset(index * (segment + gap), y - height / 2f),
                        size = Size(segment, height),
                        cornerRadius = CornerRadius(height / 2f),
                    )
                }
            }

            ProgressBarStyle.DOTS -> {
                val count = 7
                val radius = 2.5.dp.toPx()
                val step = (size.width - radius * 2) / (count - 1)
                repeat(count) { index ->
                    drawCircle(if (index < 3) fill else track, radius, Offset(radius + index * step, y))
                }
            }

            ProgressBarStyle.SPLIT_MARKER -> {
                val line = 4.dp.toPx()
                val x = size.width * 0.46f
                val gap = 4.dp.toPx()
                drawLine(fill, Offset(0f, y), Offset(x - gap, y), line, StrokeCap.Round)
                drawLine(track, Offset(x + gap, y), Offset(size.width, y), line, StrokeCap.Round)
                drawLine(fill, Offset(x, y - size.height * 0.3f), Offset(x, y + size.height * 0.3f), 2.dp.toPx(), StrokeCap.Round)
            }

            ProgressBarStyle.WAVEFORM -> {
                val count = 11
                val bar = 2.5.dp.toPx()
                val step = (size.width - bar) / (count - 1)
                repeat(count) { index ->
                    val amplitude = WaveformShape[index % WaveformShape.size] * size.height * 0.36f
                    val x = bar / 2f + index * step
                    drawLine(
                        if (index < 5) fill else track,
                        Offset(x, y - amplitude),
                        Offset(x, y + amplitude),
                        bar,
                        StrokeCap.Round,
                    )
                }
            }

            ProgressBarStyle.RIBBON -> {
                val height = (size.height * 0.34f).coerceAtLeast(6.dp.toPx())
                val top = y - height / 2f
                drawRect(track, Offset(0f, top), Size(size.width, height))
                drawRect(fill, Offset(0f, top), Size(size.width * 0.46f, height))
                drawRect(colors.tertiary, Offset(size.width * 0.38f, top), Size(size.width * 0.08f, height))
            }

            ProgressBarStyle.CAPSULE -> {
                val height = (size.height * 0.3f).coerceAtLeast(4.dp.toPx())
                drawRoundRect(
                    color = track,
                    topLeft = Offset(0f, y - height / 2f),
                    size = Size(size.width, height),
                    cornerRadius = CornerRadius(height / 2f),
                )
                drawRoundRect(
                    color = fill,
                    topLeft = Offset(0f, y - height / 2f),
                    size = Size(size.width * 0.46f, height),
                    cornerRadius = CornerRadius(height / 2f),
                )
            }
        }
    }
}

private val WaveformShape = floatArrayOf(0.35f, 0.7f, 1f, 0.55f, 0.85f, 0.4f, 0.75f, 0.5f, 0.9f, 0.45f, 0.6f)

@Composable
internal fun MotionMini(
    speed: AnimationSpeed,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val y = size.height / 2f
        val dot = (size.height * 0.16f).coerceAtLeast(2.dp.toPx())
        drawCircle(colors.primary, dot, Offset(size.width * 0.22f, y))
        val trail = when (speed) {
            AnimationSpeed.NONE -> 0
            AnimationSpeed.SLOW -> 1
            AnimationSpeed.FAST -> 3
        }
        repeat(trail) { index ->
            val start = size.width * (0.36f + index * 0.16f)
            drawLine(
                color = colors.primary.copy(alpha = 0.75f - index * 0.22f),
                start = Offset(start, y),
                end = Offset(start + size.width * 0.14f, y),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        if (speed == AnimationSpeed.NONE) {
            drawLine(
                color = colors.onSurface.copy(alpha = 0.4f),
                start = Offset(size.width * 0.5f, y - dot),
                end = Offset(size.width * 0.5f, y + dot),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 3f)),
            )
        }
    }
}

@Composable
internal fun ClassicColorsMini(
    album: Boolean,
    palette: ArtworkPalette?,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val colors = MaterialTheme.colorScheme
    val deep = if (album) {
        palette?.deepColor?.let(::Color) ?: colors.primaryContainer
    } else {
        colors.surfaceContainerHighest
    }
    val play = if (album) {
        palette?.accentColor?.let(::Color) ?: colors.onPrimaryContainer
    } else {
        colors.onSurface
    }
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(deep),
        contentAlignment = Alignment.Center,
    ) {
        if (album) {
            val edge = palette?.edgeColors?.firstOrNull()?.let(::Color) ?: colors.primary
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxWidth(0.5f)
                    .fillMaxHeight(0.5f)
                    .clip(CircleShape)
                    .background(edge.copy(alpha = 0.55f)),
            )
        }
        Box(
            Modifier
                .fillMaxWidth(0.44f)
                .fillMaxHeight(0.24f)
                .clip(CircleShape)
                .background(play),
        )
    }
}

@Composable
internal fun PausedCoverMini(
    shrinks: Boolean,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        ArtworkImage(
            model = null,
            contentDescription = null,
            modifier = Modifier.fillMaxWidth(if (shrinks) 0.46f else 0.72f).aspectRatio(1f),
            shape = if (shrinks) CircleShape else RoundedCornerShape(6.dp),
        )
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(5.dp)
                .size(width = 3.dp, height = 9.dp)
                .clip(CircleShape)
                .background(colors.primary),
        )
    }
}

@Composable
internal fun LyricMini(
    aboveProgress: Boolean,
    shown: Boolean = true,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceContainerHighest),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 7.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            if (shown && !aboveProgress) {
                Box(
                    Modifier
                        .fillMaxWidth(0.9f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                )
            }
            MiniLine(width = 0.95f, color = colors.onSurface, height = 3.dp)
            MiniLine(width = 0.6f, color = colors.onSurfaceVariant)
            if (shown && aboveProgress) {
                Box(
                    Modifier
                        .fillMaxWidth(0.9f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                )
            }
            Box(
                Modifier
                    .fillMaxWidth(0.7f)
                    .height(2.dp)
                    .clip(CircleShape)
                    .background(colors.onSurfaceVariant.copy(alpha = 0.4f)),
            )
        }
    }
}

@Composable
internal fun LyricSizeMini(
    percent: Int,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val colors = MaterialTheme.colorScheme
    val height = when {
        percent <= 85 -> 2.5.dp
        percent >= 140 -> 5.dp
        else -> 3.5.dp
    }
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceContainerHighest),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 7.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            MiniLine(width = 0.95f, color = colors.onSurface, height = 3.dp)
            Box(
                Modifier
                    .fillMaxWidth(0.9f)
                    .height(height)
                    .clip(CircleShape)
                    .background(colors.primary),
            )
            MiniLine(width = 0.6f, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun PlayButtonMini(
    style: PlayButtonStyle,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        val shape = when (style) {
            PlayButtonStyle.SHAPE -> RoundedCornerShape(side * 0.3f)
            PlayButtonStyle.PILL, PlayButtonStyle.CIRCLE -> CircleShape
            PlayButtonStyle.GLYPH -> RoundedCornerShape(0.dp)
        }
        val pill = style == PlayButtonStyle.PILL
        Box(
            modifier = Modifier
                .width(if (pill) side else side * 0.82f)
                .height(if (pill) side * 0.56f else side * 0.82f)
                .clip(shape)
                .background(if (style == PlayButtonStyle.GLYPH) Color.Transparent else colors.primary),
            contentAlignment = Alignment.Center,
        ) {
            val ink = if (style == PlayButtonStyle.GLYPH) colors.primary else colors.onPrimary
            Canvas(Modifier.size(side * if (style == PlayButtonStyle.GLYPH) 0.62f else 0.36f)) {
                val path = Path().apply {
                    moveTo(size.width * 0.18f, 0f)
                    lineTo(size.width, size.height / 2f)
                    lineTo(size.width * 0.18f, size.height)
                    close()
                }
                drawPath(path, ink)
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TitleSizeMini(
    size: PlayerTitleSize,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val share = when (size) {
        PlayerTitleSize.COMPACT -> 0.42f
        PlayerTitleSize.REGULAR -> 0.58f
        PlayerTitleSize.LARGE -> 0.78f
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        // Sized from the art box in dp, so a large system font cannot push the specimen out of its tile.
        val glyph = with(LocalDensity.current) { (minOf(maxWidth, maxHeight) * share).toSp() }
        Text(
            stringResource(R.string.settings_aa),
            style = MaterialTheme.typography.titleMediumEmphasized.copy(fontSize = glyph, lineHeight = glyph),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}
