package com.tanos.inami.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MusicOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.designsystem.LocalHapticController

/**
 * Empty state: a decorative shape illustration, an emphasized message, an optional hint and action.
 * [compact] fits inside sheets, dialogs and cards (smaller illustration, no full-size box).
 */
@Composable
fun InamiEmptyState(
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.MusicOff,
    hint: String? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    compact: Boolean = false,
    verticalBias: Float = 0.5f,
) {
    StateLayout(modifier = modifier, compact = compact, liveRegion = LiveRegionMode.Polite, verticalBias = verticalBias) {
        StateIllustration(
            icon = icon,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            compact = compact,
        )
        Text(
            message,
            style = if (compact) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleLargeEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null) {
            val haptic = LocalHapticController.current
            val click = { haptic.quickClick(); onAction() }
            if (compact) {
                FilledTonalButton(onClick = click, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp)) {
                    Text(actionLabel)
                }
            } else {
                Button(onClick = click, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp)) {
                    Text(actionLabel)
                }
            }
        }
    }
}

/** Error state with the same layout as [InamiEmptyState], on the error container and announced assertively. */
@Composable
fun InamiErrorState(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    compact: Boolean = false,
) {
    if (PerfDiagnostics.enabled) {
        LaunchedEffect(message) { PerfDiagnostics.event("message") { "kind=error_page text=${PerfDiagnostics.quote(message)}" } }
    }
    StateLayout(modifier = modifier, compact = compact, liveRegion = LiveRegionMode.Assertive) {
        StateIllustration(
            icon = Icons.Outlined.ErrorOutline,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            compact = compact,
        )
        Text(
            message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (actionLabel != null) {
            val haptic = LocalHapticController.current
            FilledTonalButton(
                onClick = { haptic.quickClick(); onAction() },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun StateLayout(
    modifier: Modifier,
    compact: Boolean,
    liveRegion: LiveRegionMode,
    verticalBias: Float = 0.5f,
    content: @Composable () -> Unit,
) {
    val layout: @Composable (Modifier) -> Unit = { extra ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .padding(if (compact) 16.dp else 24.dp)
                .then(extra)
                .semantics(mergeDescendants = true) { this.liveRegion = liveRegion },
        ) { content() }
    }
    if (compact) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { layout(Modifier) }
    } else {
        BoxWithConstraints(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            layout(Modifier.offset(y = maxHeight * (verticalBias - 0.5f)))
        }
    }
}

@Composable
private fun StateIllustration(icon: ImageVector, containerColor: Color, contentColor: Color, compact: Boolean) {
    val container: Dp = if (compact) 64.dp else 96.dp
    Box(
        modifier = Modifier.size(container).background(containerColor, InamiDecorativeShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(if (compact) 28.dp else 40.dp), tint = contentColor)
    }
}
