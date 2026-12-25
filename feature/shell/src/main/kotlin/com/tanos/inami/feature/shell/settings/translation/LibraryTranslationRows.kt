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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.LibraryTranslationPlan
import com.tanos.inami.data.TranslationBatchStatus
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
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
        subtitle = stringResource(R.string.settings_translations_are_saved_ahead_of_time_for),
        checked = on,
        onCheckedChange = { if (it) viewModel.ask() else viewModel.turnOff() },
        feature = FeatureId.SAVE_TRANSLATIONS,
    )
    SettingsRevealedRows(on) {
        ProgressRow(status, onStart = viewModel::start, onResume = viewModel::resume, onStop = viewModel::turnOff)
        if (status != TranslationBatchStatus.Idle) {
            SettingsNavigationRow(
                icon = Icons.Rounded.Translate,
                title = stringResource(R.string.settings_song_by_song),
                subtitle = stringResource(R.string.settings_what_was_translated_and_what_wasnt),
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
                    title = stringResource(R.string.settings_new_songs_are_translated),
                    subtitle = stringResource(R.string.settings_as_soon_as_they_have_lyrics),
                    actionLabel = stringResource(R.string.settings_check_all),
                    onClick = onStart,
                    icon = Icons.Rounded.Translate,
                )
                is TranslationBatchStatus.Running -> {
                    SettingsActionRow(
                        title = if (shown.total == 0) stringResource(R.string.settings_getting_ready) else stringResource(R.string.settings_translating_2),
                        subtitle = if (shown.total == 0) {
                            stringResource(R.string.settings_starts_as_soon_as_there_is_a)
                        } else {
                            stringResource(R.string.settings_of_songs, shown.done.grouped(), shown.total.grouped())
                        },
                        actionLabel = stringResource(R.string.settings_stop),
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
                    title = stringResource(R.string.settings_stopped_2),
                    subtitle = stringResource(R.string.settings_what_is_translated_already_stays_saved),
                    actionLabel = stringResource(R.string.settings_go_on),
                    onClick = onResume,
                    icon = Icons.Rounded.Pause,
                )
                is TranslationBatchStatus.Completed -> SettingsActionRow(
                    title = if (shown.failed == 0) stringResource(R.string.settings_everything_is_translated) else stringResource(R.string.settings_almost_everything_is_translated),
                    subtitle = finishedLine(shown),
                    actionLabel = if (shown.failed == 0) stringResource(R.string.settings_check_all) else stringResource(R.string.shell_try_again),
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
        title = { Text(if (plan.songs == 1) stringResource(R.string.settings_translate_1_song) else stringResource(R.string.settings_translate_songs, plan.songs.grouped())) },
        text = {
            Text(stringResource(R.string.settings_that_takes_about_of_data_and_goes, size))
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_not_now)) }
        },
        confirmButton = {
            TextButton(onClick = { haptic.toggleSwitch(); onConfirm() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_translate)) }
        },
    )
}
