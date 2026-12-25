package com.tanos.inami.feature.shell.settings.about

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.groupInnerCorner
import com.tanos.inami.designsystem.theme.groupOuterCorner
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.searchTargetModifier

private const val LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html"
private const val STACK_FROM_FONT_SCALE = 1.3f
private val Outer: Dp @Composable @ReadOnlyComposable get() = groupOuterCorner()
private val Inner: Dp @Composable @ReadOnlyComposable get() = groupInnerCorner(standard = 8.dp)
private val PressedInner: Dp @Composable @ReadOnlyComposable get() = groupInnerCorner(pressed = true)
private val Gap = 4.dp

private data class Corners(val topStart: Dp, val topEnd: Dp, val bottomStart: Dp, val bottomEnd: Dp)

/** The source code takes the big tile, as the one thing the other two belong to. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun OpenSourceTiles(onOpen: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val found = searchTargetModifier(stringResource(R.string.about_source_code), cardShapes.small, onCard = true)
    val source = @Composable { corners: Corners, modifier: Modifier ->
        LinkTile(corners, colors.secondaryContainer, colors.onSecondaryContainer, onClick = { onOpen(InamiConstants.RELEASE_SOURCE_URL) }, modifier.then(found)) {
            Box(Modifier.size(64.dp).background(colors.secondary, MaterialShapes.Clover4Leaf.toShape()), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Code, contentDescription = null, tint = colors.onSecondary, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.weight(1f).heightIn(min = 24.dp))
            Text(stringResource(R.string.about_source_code), style = MaterialTheme.typography.titleLargeEmphasized)
            Text(stringResource(R.string.about_source_code_of, InamiConstants.APP_VERSION), style = MaterialTheme.typography.bodyMedium)
        }
    }
    val report = @Composable { corners: Corners, modifier: Modifier ->
        SmallTile(corners, Icons.Rounded.BugReport, R.string.about_report, R.string.about_report_where, modifier) {
            onOpen("${InamiConstants.REPOSITORY_URL}/issues")
        }
    }
    val licence = @Composable { corners: Corners, modifier: Modifier ->
        SmallTile(corners, Icons.Rounded.Gavel, R.string.about_licence, R.string.about_licence_name, modifier) { onOpen(LICENSE_URL) }
    }
    if (LocalDensity.current.fontScale > STACK_FROM_FONT_SCALE) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Gap)) {
            source(Corners(Outer, Outer, Inner, Inner), Modifier.fillMaxWidth().height(IntrinsicSize.Min))
            report(Corners(Inner, Inner, Inner, Inner), Modifier.fillMaxWidth())
            licence(Corners(Inner, Inner, Outer, Outer), Modifier.fillMaxWidth())
        }
        return
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        source(Corners(Outer, Inner, Outer, Inner), Modifier.weight(1.15f).fillMaxHeight())
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Gap)) {
            report(Corners(Inner, Outer, Inner, Inner), Modifier.fillMaxWidth().weight(1f))
            licence(Corners(Inner, Inner, Inner, Outer), Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun SmallTile(corners: Corners, icon: ImageVector, title: Int, caption: Int, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    LinkTile(corners, colors.surfaceContainer, colors.onSurface, onClick, modifier) {
        Icon(icon, contentDescription = null, tint = colors.primary)
        Text(stringResource(title), style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.padding(top = 12.dp))
        Text(stringResource(caption), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    }
}

/** The corners towards the other tiles open up while a tile is held. */
@Composable
private fun LinkTile(
    corners: Corners,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier,
    body: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val haptic = LocalHapticController.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val inner by animateDpAsState(if (pressed) PressedInner else Inner, InamiMotion.current.fastSpatial(), label = "aboutTile")
    val resting = Inner
    fun Dp.held() = if (this == resting) inner.coerceAtLeast(0.dp) else this
    Surface(
        onClick = { haptic.quickClick(); onClick() },
        shape = RoundedCornerShape(corners.topStart.held(), corners.topEnd.held(), corners.bottomEnd.held(), corners.bottomStart.held()),
        color = container,
        contentColor = content,
        interactionSource = interactionSource,
        modifier = modifier,
    ) { Column(Modifier.padding(16.dp), content = body) }
}
