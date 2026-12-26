package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.groupInnerCorner
import com.tanos.inami.designsystem.theme.groupRowShape
import com.tanos.inami.feature.shell.R
import kotlinx.coroutines.launch

/** Asks which player editor to open. [onChoose] runs while the sheet slides out, so the editor comes in behind it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlayerLookModeSheet(onChoose: (advanced: Boolean) -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var chosen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    fun choose(advanced: Boolean) {
        if (chosen) return
        chosen = true
        haptic.quickClick()
        onChoose(advanced)
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            Text(
                stringResource(R.string.settings_how_do_you_want_to_shape_the),
                style = MaterialTheme.typography.headlineMediumEmphasized,
                modifier = Modifier
                    .padding(start = 8.dp, end = 8.dp, bottom = 24.dp)
                    .semantics { heading() },
            )
            ModeRow(
                first = true,
                icon = Icons.Rounded.AutoAwesome,
                title = stringResource(R.string.settings_simple),
                body = stringResource(R.string.settings_look_cover_style_and_extras_on_one),
                badge = MaterialShapes.Cookie9Sided,
                pressedBadge = MaterialShapes.SoftBurst,
                container = colors.primaryContainer,
                content = colors.onPrimaryContainer,
                bodyColor = colors.onPrimaryContainer,
                badgeColor = colors.primary,
                iconColor = colors.onPrimary,
                onClick = { choose(advanced = false) },
            )
            ModeRow(
                first = false,
                icon = Icons.Rounded.Tune,
                title = stringResource(R.string.settings_advanced),
                body = stringResource(R.string.settings_the_full_sheet_every_part_of_the),
                badge = MaterialShapes.Square,
                pressedBadge = MaterialShapes.Cookie4Sided,
                container = colors.surfaceContainerHigh,
                content = colors.onSurface,
                bodyColor = colors.onSurfaceVariant,
                badgeColor = colors.secondaryContainer,
                iconColor = colors.onSecondaryContainer,
                onClick = { choose(advanced = true) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModeRow(
    first: Boolean,
    icon: ImageVector,
    title: String,
    body: String,
    badge: RoundedPolygon,
    pressedBadge: RoundedPolygon,
    container: Color,
    content: Color,
    bodyColor: Color,
    badgeColor: Color,
    iconColor: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val inner by animateDpAsState(groupInnerCorner(pressed), InamiMotion.current.fastSpatial(), label = "modeRowCorner")
    Surface(
        onClick = onClick,
        shape = groupRowShape(first = first, last = !first, inner = inner.coerceAtLeast(0.dp)),
        color = container,
        contentColor = content,
        interactionSource = interaction,
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MorphingShapeBadge(
                from = badge,
                to = pressedBadge,
                morphed = pressed,
                color = badgeColor,
                modifier = Modifier.size(64.dp),
            ) {
                Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(28.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = bodyColor)
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
        }
    }
}
