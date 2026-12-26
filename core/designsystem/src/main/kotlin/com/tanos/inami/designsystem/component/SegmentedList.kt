package com.tanos.inami.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.groupInnerCorner
import com.tanos.inami.designsystem.theme.groupOuterCorner

/** Connected-list geometry shared with the settings groups: big outer corners, tight inner ones. */
object SegmentedListDefaults {
    val OuterCorner: Dp @Composable @ReadOnlyComposable get() = groupOuterCorner()
    val InnerCorner: Dp @Composable @ReadOnlyComposable get() = groupInnerCorner()
    val PressedInnerCorner: Dp @Composable @ReadOnlyComposable get() = groupInnerCorner(pressed = true)
    val Gap: Dp = 3.dp
    val SectionSpacing: Dp = 20.dp
    val ContentPadding = PaddingValues(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)
}

private const val DisabledContentAlpha = 0.38f

/**
 * One row of a segmented (gapped, connected) list. The first and last rows of a group take the outer
 * corner, pressing morphs the inner corners open on a spatial spring, and the container colour moves on
 * an effects spring. Shape and fill are read in the draw phase, so press and selection never recompose
 * the row content.
 */
@Composable
fun SegmentedListItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentPadding: PaddingValues = SegmentedListDefaults.ContentPadding,
    onClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val motion = InamiMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val innerCorner = animateDpAsState(
        targetValue = if (pressed && onClick != null) SegmentedListDefaults.PressedInnerCorner else SegmentedListDefaults.InnerCorner,
        animationSpec = motion.tuned(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "segmentedInnerCorner",
    )
    val fill = animateColorAsState(containerColor, motion.effects(), label = "segmentedFill")
    val outerCorner = SegmentedListDefaults.OuterCorner
    val first = index == 0
    val last = index == count - 1
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .graphicsLayer {
                val inner = innerCorner.value.coerceAtLeast(0.dp)
                val top = if (first) outerCorner else inner
                val bottom = if (last) outerCorner else inner
                shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
                clip = true
            }
            .drawBehind { drawRect(fill.value) }
            .then(
                if (onClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        enabled = enabled,
                        onClickLabel = onClickLabel,
                        onLongClickLabel = onLongClickLabel,
                        onLongClick = onLongClick,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .alpha(if (enabled) 1f else DisabledContentAlpha)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

@Composable
fun SegmentedListHeader(
    text: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 8.dp, top = SegmentedListDefaults.SectionSpacing, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        trailing()
    }
}
