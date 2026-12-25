package com.tanos.inami.feature.shell.settings.translation

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.LibraryTranslationPlan
import com.tanos.inami.data.TranslationBatchStatus
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.settings.LocalSettingsLinks
import com.tanos.inami.feature.shell.settings.SettingsActionRow
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.songinfo.grouped
import com.tanos.inami.feature.shell.storage.formatBytes
import com.tanos.inami.model.FeatureId

internal const val WHOLE_LIBRARY_TITLE = "Translate my whole library"

@Composable
internal fun LibraryTranslationRows(on: Boolean, viewModel: LibraryTranslationViewModel = hiltViewModel()) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val plan by viewModel.plan.collectAsStateWithLifecycle()

    SwitchRow(
        title = WHOLE_LIBRARY_TITLE,
        subtitle = "Translations are saved ahead of time, for new songs too. They work offline.",
        checked = on,
        onCheckedChange = { if (it) viewModel.ask() else viewModel.turnOff() },
        feature = FeatureId.SAVE_TRANSLATIONS,
    )
    SettingsRevealedRows(on) {
        ProgressRow(status, onStart = viewModel::start, onResume = viewModel::resume, onStop = viewModel::turnOff)
        if (status != TranslationBatchStatus.Idle) {
            SettingsNavigationRow(
                icon = Icons.Rounded.Translate,
                title = "Song by song",
                subtitle = "What was translated and what wasn't",
                onClick = LocalSettingsLinks.current.translationProgress,
            )
        }
    }
    plan?.let { PlanDialog(it, onConfirm = viewModel::confirm, onDismiss = viewModel::dismiss) }
}

@Composable
private fun ProgressRow(status: TranslationBatchStatus, onStart: () -> Unit, onResume: () -> Unit, onStop: () -> Unit) {
    AnimatedContent(
        targetState = status,
        contentKey = { it::class },
        transitionSpec = InamiMotion.current.crossfade(),
        modifier = Modifier.fillMaxWidth(),
        label = "libraryTranslation",
    ) { shown ->
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (shown) {
                TranslationBatchStatus.Idle -> SettingsActionRow(
                    title = "New songs are translated",
                    subtitle = "As soon as they have lyrics",
                    actionLabel = "Check all",
                    onClick = onStart,
                    icon = Icons.Rounded.Translate,
                )
                is TranslationBatchStatus.Running -> {
                    SettingsActionRow(
                        title = if (shown.total == 0) "Getting ready" else "Translating",
                        subtitle = if (shown.total == 0) {
                            "Starts as soon as there is a connection"
                        } else {
                            "${shown.done.grouped()} of ${shown.total.grouped()} songs"
                        },
                        actionLabel = "Stop",
                        onClick = onStop,
                        icon = Icons.Rounded.Translate,
                    )
                    if (shown.total == 0) {
                        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearWavyProgressIndicator(
                            progress = { shown.done.toFloat() / shown.total },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                TranslationBatchStatus.Stopped -> SettingsActionRow(
                    title = "Stopped",
                    subtitle = "What is translated already stays saved",
                    actionLabel = "Go on",
                    onClick = onResume,
                    icon = Icons.Rounded.Pause,
                )
                is TranslationBatchStatus.Completed -> SettingsActionRow(
                    title = if (shown.failed == 0) "Everything is translated" else "Almost everything is translated",
                    subtitle = finishedLine(shown),
                    actionLabel = if (shown.failed == 0) "Check all" else "Try again",
                    onClick = onStart,
                    icon = if (shown.failed == 0) Icons.Rounded.DoneAll else Icons.Rounded.PriorityHigh,
                )
            }
        }
    }
}

private fun finishedLine(done: TranslationBatchStatus.Completed): String {
    val new = "${done.translated.grouped()} new"
    val kept = if (done.skipped > 0) ", ${done.skipped.grouped()} needed nothing" else ""
    val failed = if (done.failed > 0) ", ${done.failed.grouped()} didn't work" else ""
    return new + kept + failed
}

@Composable
private fun PlanDialog(plan: LibraryTranslationPlan, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    val size = formatBytes(LocalContext.current, plan.bytes)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (plan.songs == 1) "Translate 1 song?" else "Translate ${plan.songs.grouped()} songs?") },
        text = {
            Text("That takes about $size of data and goes on in the background. After that, new songs are translated by themselves.")
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Not now") }
        },
        confirmButton = {
            TextButton(onClick = { haptic.toggleSwitch(); onConfirm() }, shapes = ButtonDefaults.shapes()) { Text("Translate") }
        },
    )
}
