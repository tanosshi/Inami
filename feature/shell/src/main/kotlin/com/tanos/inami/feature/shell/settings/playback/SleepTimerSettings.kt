package com.tanos.inami.feature.shell.settings.playback

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.feature.player.SleepTimerSheet
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsNote
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsRowChevron
import com.tanos.inami.feature.shell.settings.SettingsSliderRow
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SleepTimerViewModel
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.feature.shell.settings.settingsToneColors
import com.tanos.inami.feature.shell.settings.songinfo.CheckRow
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.AutomaticSleepTimerInactivityCheck
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import com.tanos.inami.playback.SleepTimerState
import java.util.Calendar
import kotlin.math.roundToInt

private const val SLEEP_TIMER_TITLE = "Sleep timer"
private const val AUTOMATIC_TITLE = "Automatic sleep timer"
private const val BEDTIME_STEP_MINUTES = 15
private const val LAST_BEDTIME_MINUTES = 23 * 60 + 45

private enum class AutomaticSleep(val label: String, val schedule: AutomaticSleepTimerSchedule?) {
    OFF("Off", null),
    NIGHTLY("Every night", AutomaticSleepTimerSchedule.MIDNIGHT),
    IDLE("When idle", AutomaticSleepTimerSchedule.PHONE_INACTIVITY),
}

/** Two rows that say what is going to stop the music. Everything else is in the sheet behind each of them. */
@Composable
internal fun SleepTimerSettings(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    timer: SleepTimerViewModel = hiltViewModel(),
) {
    val state by timer.state.collectAsStateWithLifecycle()
    var choosing by rememberSaveable { mutableStateOf(false) }
    SleepTimerRow(state, onOpen = { choosing = true }, onStop = timer::cancel)
    AutomaticSleepRow(settings, viewModel)

    if (choosing) {
        SleepTimerSheet(
            state = state,
            onStartDuration = { timer.start(it); choosing = false },
            onStartEndOfTrack = { timer.startEndOfTrack(); choosing = false },
            onExtend = timer::extend,
            onPause = timer::pause,
            onResume = timer::resume,
            onCancel = { timer.cancel(); choosing = false },
            onDismiss = { choosing = false },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SleepTimerRow(state: SleepTimerState, onOpen: () -> Unit, onStop: () -> Unit) {
    val haptic = LocalHapticController.current
    val on = state != SleepTimerState.Inactive
    val colors = MaterialTheme.colorScheme
    val (restContainer, restTint) = settingsToneColors()
    SettingsNavigationRow(
        icon = settingsIconFor(SLEEP_TIMER_TITLE),
        title = SLEEP_TIMER_TITLE,
        subtitle = when (state) {
            SleepTimerState.Inactive -> stringResource(R.string.settings_off)
            is SleepTimerState.Running -> stringResource(R.string.settings_stops_in_min, state.remainingMs.minutesLeft())
            is SleepTimerState.Paused -> stringResource(R.string.settings_paused_min_left, state.remainingMs.minutesLeft())
            SleepTimerState.EndOfTrack -> stringResource(R.string.settings_at_the_end_of_the_song)
        },
        onClick = onOpen,
        iconContainer = if (on) colors.primaryContainer else restContainer,
        iconTint = if (on) colors.onPrimaryContainer else restTint,
        trailing = {
            if (on) {
                FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
                        onStop()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.settings_stop)) }
            } else {
                SettingsRowChevron()
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutomaticSleepRow(settings: AppSettings, viewModel: SettingsViewModel) {
    val automatic = settings.automaticSleep
    val stuck = automatic == AutomaticSleep.IDLE && settings.automaticSleepTimerInactivityChecks.isEmpty()
    var choosing by rememberSaveable { mutableStateOf(false) }
    SettingsNavigationRow(
        icon = settingsIconFor(AUTOMATIC_TITLE),
        title = AUTOMATIC_TITLE,
        subtitle = when {
            stuck -> stringResource(R.string.settings_choose_what_counts_as_idle)
            automatic == AutomaticSleep.NIGHTLY -> stringResource(
                R.string.settings_every_night_from,
                formatClockTime(LocalContext.current, settings.automaticSleepTimerBedtimeMinutes),
            )
            automatic == AutomaticSleep.IDLE -> stringResource(R.string.settings_when_you_seem_asleep)
            else -> stringResource(R.string.settings_off)
        },
        subtitleColor = if (stuck) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        onClick = { choosing = true },
    )
    if (choosing) {
        ModalBottomSheet(
            onDismissRequest = { choosing = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) { AutomaticSleepSheetContent(settings, viewModel) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AutomaticSleepSheetContent(settings: AppSettings, viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val automatic = settings.automaticSleep
    val signs = settings.automaticSleepTimerInactivityChecks
    val stuck = automatic == AutomaticSleep.IDLE && signs.isEmpty()
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            AUTOMATIC_TITLE,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = when {
                stuck -> stringResource(R.string.settings_choose_at_least_one_sign_below_or)
                automatic == AutomaticSleep.OFF -> stringResource(R.string.settings_music_only_stops_when_you_start_a)
                automatic == AutomaticSleep.NIGHTLY -> stringResource(
                    R.string.settings_music_that_plays_at_or_later_fades,
                    formatClockTime(context, settings.automaticSleepTimerBedtimeMinutes),
                )
                else -> stringResource(R.string.settings_music_fades_out_when_it_looks_like)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = if (stuck) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        InamiConnectedChoiceGroup(
            options = AutomaticSleep.entries,
            selected = automatic,
            onSelect = { viewModel.setAutomaticSleepTimer(it.schedule) },
            label = AutomaticSleep::label,
            modifier = Modifier.fillMaxWidth(),
        )
        SettingsRevealedRows(automatic == AutomaticSleep.NIGHTLY) {
            SettingsSliderRow(
                title = stringResource(R.string.settings_bedtime),
                value = settings.automaticSleepTimerBedtimeMinutes.toFloat(),
                valueRange = 0f..LAST_BEDTIME_MINUTES.toFloat(),
                steps = LAST_BEDTIME_MINUTES / BEDTIME_STEP_MINUTES - 1,
                valueLabel = { formatClockTime(context, it.roundToInt()) },
                onValueCommit = { viewModel.setAutomaticSleepTimerBedtimeMinutes(it.roundToInt()) },
                icon = settingsIconFor(AUTOMATIC_TITLE),
            )
        }
        SettingsRevealedRows(automatic == AutomaticSleep.IDLE) {
            AutomaticSleepTimerInactivityCheck.entries.forEach { sign ->
                CheckRow(
                    title = sign.label,
                    checked = sign in signs,
                    onToggle = { viewModel.toggleSleepSign(sign) },
                )
            }
            SettingsNote(stringResource(R.string.settings_one_of_these_is_enough_to_stop))
        }
    }
}

private val AppSettings.automaticSleep: AutomaticSleep
    get() = AutomaticSleep.entries.first { it.schedule == automaticSleepTimerSchedule.takeIf { automaticSleepTimerEnabled } }

/** Rounded up, so a timer of 30 minutes starts at 30 and ends at 1. */
internal fun Long.minutesLeft(): Long = ((this + 59_999) / 60_000).coerceAtLeast(1)

/** Follows the phone's 12 or 24 hour clock. */
private fun formatClockTime(context: Context, minutesOfDay: Int): String {
    val time = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minutesOfDay / 60)
        set(Calendar.MINUTE, minutesOfDay % 60)
    }
    return DateFormat.getTimeFormat(context).format(time.time)
}

private val AutomaticSleepTimerInactivityCheck.label: String
    get() = when (this) {
        AutomaticSleepTimerInactivityCheck.WIFI_DISABLED -> "Wi-Fi is off"
        AutomaticSleepTimerInactivityCheck.PHONE_LOCKED_5_MIN -> "Phone locked for 5 minutes"
        AutomaticSleepTimerInactivityCheck.NO_MANUAL_TRACK_CHANGE_3_SONGS -> "3 songs in a row without a skip"
        AutomaticSleepTimerInactivityCheck.SCREEN_OFF_10_MIN -> "Screen off for 10 minutes"
        AutomaticSleepTimerInactivityCheck.NO_TOUCH_INPUT_15_MIN -> "Inami not touched for 15 minutes"
        AutomaticSleepTimerInactivityCheck.LOW_MOTION -> "Phone lying still for 10 minutes"
        AutomaticSleepTimerInactivityCheck.DO_NOT_DISTURB_ON -> "Do Not Disturb is on"
        AutomaticSleepTimerInactivityCheck.NOT_CHARGING -> "Phone isn't charging"
        AutomaticSleepTimerInactivityCheck.HEADPHONES_DISCONNECTED -> "No headphones connected"
    }
