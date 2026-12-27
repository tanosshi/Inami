package com.tanos.inami.feature.shell.news

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.update.UpdateInstall
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.feature.shell.R

private const val TRACK_ALPHA = 0.24f

/** What the download or installation is doing. Takes no room while there is nothing to say. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UpdateInstallStatus(
    install: UpdateInstall,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    var told by remember { mutableStateOf(install::class) }
    LaunchedEffect(install::class) {
        if (told == install::class) return@LaunchedEffect
        told = install::class
        when (install) {
            is UpdateInstall.Ready -> haptic.successPulse()
            is UpdateInstall.Failed -> haptic.elasticBounce()
            else -> Unit
        }
    }
    // Keeps the last words while they fold away.
    var shown by remember { mutableStateOf(install) }
    if (install != UpdateInstall.Idle && shown != install) shown = install
    AnimatedVisibility(
        visible = install != UpdateInstall.Idle,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val title = shown.title()
            Text(
                title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Text(shown.detail(), style = MaterialTheme.typography.bodyMedium.tabularFigures())
            val bar = Modifier.fillMaxWidth().semantics { contentDescription = title }
            val track = color.copy(alpha = TRACK_ALPHA)
            when (val step = shown) {
                is UpdateInstall.Downloading -> if (step.total > 0) {
                    val progress by animateFloatAsState(
                        (step.bytes.toFloat() / step.total).coerceIn(0f, 1f),
                        motion.slowEffects(),
                        label = "updateDownload",
                    )
                    LinearWavyProgressIndicator(progress = { progress }, modifier = bar, color = color, trackColor = track)
                } else {
                    LinearWavyProgressIndicator(bar, color = color, trackColor = track)
                }
                is UpdateInstall.Preparing -> LinearWavyProgressIndicator(bar, color = color, trackColor = track)
                is UpdateInstall.Ready, is UpdateInstall.Failed, UpdateInstall.Idle -> Unit
            }
        }
    }
}

@Composable
private fun UpdateInstall.title(): String = when (this) {
    UpdateInstall.Idle -> ""
    is UpdateInstall.Downloading -> stringResource(R.string.news_downloading)
    is UpdateInstall.Preparing -> stringResource(R.string.news_getting_ready)
    is UpdateInstall.Ready -> stringResource(R.string.news_ready_to_install)
    is UpdateInstall.Failed -> stringResource(R.string.news_update_failed)
}

@Composable
private fun UpdateInstall.detail(): String {
    val context = LocalContext.current
    return when (this) {
        UpdateInstall.Idle -> ""
        is UpdateInstall.Downloading -> {
            val done = Formatter.formatShortFileSize(context, bytes)
            if (total > 0) {
                stringResource(R.string.news_download_progress, done, Formatter.formatShortFileSize(context, total))
            } else {
                stringResource(R.string.news_download_unknown, done)
            }
        }
        is UpdateInstall.Preparing -> stringResource(R.string.news_android_asks_next)
        is UpdateInstall.Ready -> stringResource(R.string.news_ready_detail)
        is UpdateInstall.Failed -> message
    }
}
