package com.tanos.inami.feature.streaming.download

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.tabularFigures

/** One line about the downloads for pages that link to them. */
data class DownloadSummary(val kind: Kind, val text: String) {
    enum class Kind { ATTENTION, RUNNING, WAITING_FOR_WIFI, PAUSED }
}

/** Null when nothing is going on: finished and stopped songs are no news. */
internal fun downloadSummary(items: List<DownloadItem>): DownloadSummary? {
    val counts = DownloadCounts.of(items)
    return when {
        counts.allWaitForWifi ->
            DownloadSummary(DownloadSummary.Kind.WAITING_FOR_WIFI, "${songs(counts.active)} waiting for Wi-Fi")
        counts.active > 0 -> DownloadSummary(
            DownloadSummary.Kind.RUNNING,
            "Saving ${songs(counts.active)}" + if (counts.attention > 0) ", ${counts.attention} failed" else "",
        )
        counts.waitingForFolder > 0 ->
            DownloadSummary(DownloadSummary.Kind.ATTENTION, "${songs(counts.waitingForFolder)} can't be saved yet")
        counts.failed > 0 -> DownloadSummary(
            DownloadSummary.Kind.ATTENTION,
            if (counts.failed == 1) "1 download failed" else "${counts.failed} downloads failed",
        )
        counts.paused > 0 -> DownloadSummary(
            DownloadSummary.Kind.PAUSED,
            if (counts.paused == 1) "1 download paused" else "${counts.paused} downloads paused",
        )
        else -> null
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadStatusRow(summary: DownloadSummary?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val scheme = MaterialTheme.colorScheme
    val shown = rememberLastShown(summary)
    AnimatedVisibility(
        visible = summary != null,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) {
        if (shown == null) return@AnimatedVisibility
        val attention = shown.kind == DownloadSummary.Kind.ATTENTION
        val content = if (attention) scheme.onErrorContainer else scheme.onSurface
        SegmentedListItem(
            index = 0,
            count = 1,
            onClick = { haptic.quickClick(); onClick() },
            onClickLabel = "Open downloads",
            containerColor = if (attention) scheme.errorContainer else scheme.surfaceContainerHigh,
            modifier = modifier,
        ) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                when (shown.kind) {
                    DownloadSummary.Kind.RUNNING -> CircularWavyProgressIndicator(Modifier.size(24.dp))
                    DownloadSummary.Kind.ATTENTION -> Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = content)
                    DownloadSummary.Kind.WAITING_FOR_WIFI -> Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = content)
                    DownloadSummary.Kind.PAUSED -> Icon(Icons.Rounded.Pause, contentDescription = null, tint = content)
                }
            }
            Text(
                text = shown.text,
                style = MaterialTheme.typography.titleMediumEmphasized.tabularFigures(),
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(vertical = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = content)
        }
    }
}
