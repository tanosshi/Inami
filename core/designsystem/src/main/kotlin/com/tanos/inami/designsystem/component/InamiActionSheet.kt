package com.tanos.inami.designsystem.component

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import kotlinx.coroutines.launch

/** One thing an [InamiActionSheet] offers. */
@Immutable
class SheetAction(
    val label: String,
    val icon: ImageVector,
    /** Fits the narrow buttons at the top; screen readers still say [label]. */
    val shortLabel: String = label,
    /** What is set right now, such as a playback speed. */
    val value: String? = null,
    /** The main thing to do here, or one that is switched on. Only shown at the top. */
    val emphasized: Boolean = false,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    /** False when the action puts something else in the sheet's place, or asks first. */
    val closes: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * The menu of a song, playlist, album or folder: what it is about, the two or three things people mostly come
 * for as large buttons, and everything else in groups. Empty groups are left out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InamiActionSheet(
    title: String,
    primary: List<SheetAction>,
    groups: List<List<SheetAction>>,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    detail: String? = null,
    detailIsError: Boolean = false,
    artwork: @Composable (Modifier) -> Unit,
) {
    val haptic = LocalHapticController.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val content = SheetContent(title, subtitle, detail, detailIsError, primary, groups, artwork)
    // What was tapped may change the menu itself; the sheet slides away showing what it offered.
    var closing by remember { mutableStateOf<SheetContent?>(null) }
    LaunchedEffect(Unit) { haptic.accordionUnfold() }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    // An action may leave the screen before the sheet is gone; without this it would be open again on return.
    DisposableEffect(Unit) { onDispose { if (closing != null) currentOnDismiss() } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        val shown = closing ?: content
        InamiActionSheetContent(
            title = shown.title,
            subtitle = shown.subtitle,
            detail = shown.detail,
            detailIsError = shown.detailIsError,
            primary = shown.primary,
            groups = shown.groups,
            artwork = shown.artwork,
            onAction = { action ->
                if (closing == null) {
                    haptic.quickClick()
                    if (action.closes) closing = content
                    action.onClick()
                    if (action.closes) {
                        // Cancelled when a finger catches the sheet on its way out.
                        scope.launch { sheetState.hide() }.invokeOnCompletion { cause ->
                            closing = null
                            if (cause == null) currentOnDismiss()
                        }
                    }
                }
            },
        )
    }
}

private class SheetContent(
    val title: String,
    val subtitle: String?,
    val detail: String?,
    val detailIsError: Boolean,
    val primary: List<SheetAction>,
    val groups: List<List<SheetAction>>,
    val artwork: @Composable (Modifier) -> Unit,
)

/** What [InamiActionSheet] shows, without the sheet around it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InamiActionSheetContent(
    title: String,
    primary: List<SheetAction>,
    groups: List<List<SheetAction>>,
    onAction: (SheetAction) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    detail: String? = null,
    detailIsError: Boolean = false,
    artwork: @Composable (Modifier) -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            artwork(Modifier.size(72.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                subtitle?.takeIf(String::isNotBlank)?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                detail?.takeIf(String::isNotBlank)?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (detailIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (primary.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
            ) {
                primary.forEachIndexed { index, action ->
                    ActionTile(action, first = index == 0, last = index == primary.lastIndex, onClick = { onAction(action) })
                }
            }
        }
        groups.forEach { group ->
            if (group.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                    group.forEachIndexed { index, action ->
                        ActionRow(action, index, group.size, onClick = { onAction(action) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowScope.ActionTile(action: SheetAction, first: Boolean, last: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val container = if (action.emphasized) colors.primary else colors.secondaryContainer
    val content = if (action.emphasized) colors.onPrimary else colors.onSecondaryContainer
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val innerCorner = animateDpAsState(
        targetValue = if (pressed) SegmentedListDefaults.PressedInnerCorner else SegmentedListDefaults.InnerCorner,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "actionTileCorner",
    )
    val outerCorner = SegmentedListDefaults.OuterCorner
    Column(
        modifier = Modifier
            .weight(if (action.emphasized) 1.25f else 1f)
            .fillMaxHeight()
            .heightIn(min = 72.dp)
            .graphicsLayer {
                val inner = innerCorner.value.coerceAtLeast(0.dp)
                val start = if (first) outerCorner else inner
                val end = if (last) outerCorner else inner
                shape = RoundedCornerShape(topStart = start, topEnd = end, bottomEnd = end, bottomStart = start)
                clip = true
                alpha = if (action.enabled) 1f else DisabledAlpha
            }
            .drawBehind { drawRect(container) }
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = action.enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription = listOfNotNull(action.label, action.value).joinToString(", ")
            }
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(action.icon, contentDescription = null, tint = content)
        Text(
            text = action.shortLabel,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = content,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        action.value?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = content,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ActionRow(action: SheetAction, index: Int, count: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        index = index,
        count = count,
        modifier = Modifier.semantics { role = Role.Button },
        onClick = onClick,
        enabled = action.enabled,
        // Black themes make the sheet itself black, so the rows carry the edge.
        containerColor = colors.surfaceContainerHigh,
        contentPadding = RowPadding,
    ) {
        Icon(
            imageVector = action.icon,
            contentDescription = null,
            tint = if (action.destructive) colors.error else colors.onSurfaceVariant,
        )
        Text(
            text = action.label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (action.destructive) colors.error else colors.onSurface,
            modifier = Modifier.weight(1f),
        )
        action.value?.let {
            Text(text = it, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
        }
    }
}

private val RowPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
private const val DisabledAlpha = 0.38f
