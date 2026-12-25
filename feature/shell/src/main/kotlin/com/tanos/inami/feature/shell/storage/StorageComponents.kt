package com.tanos.inami.feature.shell.storage

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.model.CleanRisk

internal val SectionCardShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(28.dp)
internal val SectionTileShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(12.dp)
internal val SectionInnerPadding = 16.dp

/** A titled section card on `surfaceContainer`; the icon sits in a Material shape to break the card's rhythm. */
@Composable
internal fun SectionCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    iconShape: Shape = MaterialShapes.Cookie9Sided.toShape(),
    iconContainer: Color = MaterialTheme.colorScheme.secondaryContainer,
    iconTint: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    trailing: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SectionCardShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(SectionInnerPadding).animateContentSize(InamiMotion.current.spatial()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier.size(44.dp).background(iconContainer, iconShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                trailing()
            }
            content()
        }
    }
}

/** A value with its label on a tonal tile, sized by its row so neighbours line up. */
@Composable
internal fun MetricTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    content: Color = MaterialTheme.colorScheme.onSurface,
    shape: Shape = SectionTileShape,
) {
    Surface(modifier = modifier, shape = shape, color = container, contentColor = content) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                value,
                style = MaterialTheme.typography.titleLargeEmphasized.tabularFigures(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = content.copy(alpha = 0.78f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (supporting != null) {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = content.copy(alpha = 0.7f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Immutable
internal data class BarSegment(val fraction: Float, val color: Color, val label: String)

/**
 * A rounded stacked bar. Segments grow from zero on a spatial spring; a 2dp gap between them keeps neighbouring
 * colours apart for colour-blind users, and every non-empty segment gets at least a sliver so it stays visible.
 */
@Composable
internal fun StackedBar(
    segments: List<BarSegment>,
    modifier: Modifier = Modifier,
    height: Dp = 20.dp,
    track: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    val motion = InamiMotion.current
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, motion.slowSpatial()) }
    val description = segments.joinToString { "${it.label} ${(it.fraction * 100).toInt()}%" }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = description },
    ) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(track, cornerRadius = radius)
        val gap = 2.dp.toPx()
        val minimum = size.height * 0.6f
        val progress = reveal.value.coerceAtLeast(0f)
        var x = 0f
        segments.filter { it.fraction > 0f }.forEach { segment ->
            val width = (size.width * segment.fraction.coerceIn(0f, 1f) * progress).coerceAtLeast(minimum * progress)
            val drawn = (width - gap).coerceAtMost(size.width - x)
            if (drawn > 0f) {
                drawRoundRect(segment.color, topLeft = Offset(x, 0f), size = Size(drawn, size.height), cornerRadius = radius)
            }
            x += width
        }
    }
}

@Composable
internal fun LegendDot(color: Color, label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.labelLarge.tabularFigures(),
            color = LocalContentColor.current.copy(alpha = 0.78f),
            maxLines = 1,
        )
    }
}

@Composable
internal fun RiskChip(risk: CleanRisk, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (risk) {
        CleanRisk.SAFE -> colors.secondaryContainer to colors.onSecondaryContainer
        CleanRisk.CAUTION -> colors.tertiaryContainer to colors.onTertiaryContainer
        CleanRisk.DESTRUCTIVE -> colors.errorContainer to colors.onErrorContainer
    }
    Surface(modifier = modifier, shape = badgeShape, color = container, contentColor = content) {
        Text(
            risk.label(),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** A small rounded proportion bar for list rows. */
@Composable
internal fun ProportionBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), InamiMotion.current.spatial(), label = "proportionBar")
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.fillMaxWidth().height(6.dp)) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(track, cornerRadius = radius)
        val width = if (animated > 0f) (size.width * animated).coerceAtLeast(size.height) else 0f
        if (width > 0f) drawRoundRect(color, size = Size(width, size.height), cornerRadius = radius)
    }
}
