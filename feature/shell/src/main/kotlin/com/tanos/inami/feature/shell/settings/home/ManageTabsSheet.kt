package com.tanos.inami.feature.shell.settings.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.rememberReorderState
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.nav.routeMeta
import com.tanos.inami.feature.shell.nav.toNavKey
import com.tanos.inami.model.LibraryTab

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ManageTabsSheet(
    enabled: List<LibraryTab>,
    onChange: (List<LibraryTab>) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val reorder = rememberReorderState()
    var rowHeightPx by remember { mutableFloatStateOf(1f) }
    // Hidden tabs keep their place while the sheet is open, so switching one back on doesn't send it to the end.
    var order by rememberSaveable { mutableStateOf(enabled + LibraryTab.entries.filterNot { it in enabled }) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.settings_manage_tabs), style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                text = stringResource(R.string.settings_tap_to_show_or_hide_a_tab),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            order.forEachIndexed { index, tab ->
                key(tab) {
                    val shown = tab in enabled
                    val lastShown = shown && enabled.size == 1
                    val dragging = reorder.draggingIndex == index
                    val meta = remember(tab) { routeMeta(tab.toNavKey()) }
                    val container by animateColorAsState(
                        when {
                            dragging -> colors.secondaryContainer
                            shown -> colors.surfaceContainerHighest
                            else -> colors.surfaceContainer
                        },
                        motion.effects(),
                        label = "manageTabsRow",
                    )
                    SegmentedListItem(
                        checked = shown,
                        onCheckedChange = { show ->
                            haptic.toggleSwitch()
                            onChange(order.filter { if (it == tab) show else it in enabled })
                        },
                        enabled = !lastShown,
                        shapes = ListItemDefaults.segmentedShapes(index = index, count = order.size),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = container,
                            selectedContainerColor = container,
                            disabledContainerColor = container,
                        ),
                        modifier = Modifier
                            .reorderableRow(reorder, index)
                            .onSizeChanged { rowHeightPx = it.height.toFloat() },
                        leadingContent = {
                            Icon(if (shown) meta.icon else meta.outlinedIcon, contentDescription = null)
                        },
                        supportingContent = if (lastShown) {
                            { Text(stringResource(R.string.settings_one_tab_always_stays)) }
                        } else {
                            null
                        },
                        trailingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Checkbox(checked = shown, onCheckedChange = null, enabled = !lastShown)
                                ReorderHandle(
                                    state = reorder,
                                    index = index,
                                    count = order.size,
                                    rowHeightPx = rowHeightPx,
                                    onMove = { from, to ->
                                        val moved = order.toMutableList().apply { add(to, removeAt(from)) }
                                        order = moved
                                        onChange(moved.filter { it in enabled })
                                    },
                                )
                            }
                        },
                        content = { Text(meta.label) },
                    )
                }
            }
        }
        Button(
            onClick = {
                haptic.quickClick()
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text(stringResource(R.string.shell_done))
        }
    }
}
