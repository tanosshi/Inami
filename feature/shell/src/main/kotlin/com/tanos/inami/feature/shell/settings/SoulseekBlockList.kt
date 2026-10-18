package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.HiddenUploader
import com.tanos.inami.feature.shell.SoulseekUploadersViewModel
import kotlinx.coroutines.delay

/** Uploaders hidden from Soulseek results, blocked ones and those ignored for an hour, each with a way back. */
@Composable
internal fun SoulseekBlockList(viewModel: SoulseekUploadersViewModel = hiltViewModel()) {
    val uploaders by viewModel.hiddenUploaders.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val hasIgnored = uploaders.any { it.ignoredUntilMs != null }
    val now by produceState(System.currentTimeMillis(), hasIgnored) {
        while (hasIgnored) {
            delay(CLOCK_TICK_MS)
            value = System.currentTimeMillis()
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.animateContentSize(motion.spatial()),
    ) {
        SettingsSubheader("Blocked uploaders")
        AnimatedContent(
            targetState = uploaders.isEmpty(),
            transitionSpec = {
                fadeIn(motion.fadeThroughEnter()) togetherWith fadeOut(motion.effects())
            },
            label = "Soulseek block list",
        ) { empty ->
            if (empty) {
                SettingsNote(
                    "No hidden uploaders. When a Soulseek song can't be streamed, its error lets you ignore the uploader " +
                        "for an hour or block them.",
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    uploaders.forEach { uploader ->
                        key(uploader.name, uploader.ignoredUntilMs == null) {
                            HiddenUploaderRow(
                                uploader = uploader,
                                nowMs = now,
                                onShow = {
                                    haptic.quickClick()
                                    viewModel.show(uploader)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HiddenUploaderRow(uploader: HiddenUploader, nowMs: Long, onShow: () -> Unit) {
    val ignoredUntil = uploader.ignoredUntilMs
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Icon(
                imageVector = if (ignoredUntil == null) Icons.Rounded.Block else Icons.Rounded.Timer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    uploader.name,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (ignoredUntil == null) "Blocked" else "Ignored, back in ${minutesLeft(ignoredUntil, nowMs)} min",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onShow, shapes = ButtonDefaults.shapes()) {
                Text(if (ignoredUntil == null) "Unblock" else "Show again")
            }
        }
    }
}

private fun minutesLeft(untilMs: Long, nowMs: Long): Long =
    ((untilMs - nowMs + MINUTE_MS - 1) / MINUTE_MS).coerceAtLeast(1L)

private const val MINUTE_MS = 60_000L
private const val CLOCK_TICK_MS = 30_000L
