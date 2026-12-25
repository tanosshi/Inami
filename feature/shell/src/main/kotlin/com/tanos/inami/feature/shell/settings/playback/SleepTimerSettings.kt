package com.tanos.inami.feature.shell.settings.playback

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.player.SleepTimerSheet
import com.tanos.inami.feature.shell.settings.SettingsChoiceCard
import com.tanos.inami.feature.shell.settings.SettingsNote
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsSliderRow
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SleepTimerViewModel
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.feature.shell.settings.songinfo.CardActions
import com.tanos.inami.feature.shell.settings.songinfo.CheckRow
import com.tanos.inami.feature.shell.settings.songinfo.PrimaryButton
import com.tanos.inami.feature.shell.settings.songinfo.QuietButton
import com.tanos.inami.feature.shell.settings.songinfo.StateHeader
import com.tanos.inami.feature.shell.settings.songinfo.TonalButton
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

@Composable
internal fun SleepTimerSettings(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    timer: SleepTimerViewModel = hiltViewModel(),
) {
    val state by timer.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    var choosing by rememberSaveable { mutableStateOf(false) }

    SettingsPlainItem {
        SleepTimerCard(
            state = state,
            onChoose = {
                haptic.sectionOpen()
                choosing = true
            },
            onStop = timer::cancel,
        )
    }

    val automatic = AutomaticSleep.entries.first {
        it.schedule == settings.automaticSleepTimerSchedule.takeIf { settings.automaticSleepTimerEnabled }
    }
    val signs = settings.automaticSleepTimerInactivityChecks
    val bedtime = formatClockTime(LocalContext.current, settings.automaticSleepTimerBedtimeMinutes)
    val nothingChosen = automatic == AutomaticSleep.IDLE && signs.isEmpty()
    SettingsChoiceCard(
        title = AUTOMATIC_TITLE,
        subtitle = when {
            nothingChosen -> "Choose at least one sign below, or the music plays on"
            automatic == AutomaticSleep.OFF -> "Music only stops when you start a timer"
            automatic == AutomaticSleep.NIGHTLY -> "Music that plays at $bedtime or later fades out, once a night"
            else -> "Music fades out when it looks like you fell asleep"
        },
        subtitleColor = if (nothingChosen) MaterialTheme.colorScheme.error else Color.Unspecified,
        options = AutomaticSleep.entries,
        selected = automatic,
        onSelect = { viewModel.setAutomaticSleepTimer(it.schedule) },
        label = AutomaticSleep::label,
    )
    SettingsRevealedRows(automatic == AutomaticSleep.NIGHTLY) {
        val context = LocalContext.current
        SettingsSliderRow(
            title = "Bedtime",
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
        SettingsNote("One of these is enough to stop the music.")
    }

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

@Composable
private fun SleepTimerCard(state: SleepTimerState, onChoose: () -> Unit, onStop: () -> Unit) {
    val shape = MaterialTheme.shapes.extraLarge
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().then(searchTargetModifier(SLEEP_TIMER_TITLE, shape, onCard = true)),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            StateHeader(
                icon = Icons.Rounded.Bedtime,
                title = when (state) {
                    SleepTimerState.Inactive -> SLEEP_TIMER_TITLE
                    is SleepTimerState.Running -> "${state.remainingMs.minutesLeft()} min left"
                    is SleepTimerState.Paused -> "Paused at ${state.remainingMs.minutesLeft()} min"
                    SleepTimerState.EndOfTrack -> "Stops after this song"
                },
                detail = when (state) {
                    SleepTimerState.Inactive -> "Fades the music out after a while, so you can fall asleep to it"
                    is SleepTimerState.Running -> "Then the music fades out"
                    is SleepTimerState.Paused -> "The timer waits until you go on with it"
                    SleepTimerState.EndOfTrack -> "The sleep timer is on"
                },
            )
            CardActions {
                if (state == SleepTimerState.Inactive) {
                    PrimaryButton("Start now", onChoose)
                } else {
                    TonalButton("Change", onChoose)
                    QuietButton("Stop timer", onStop)
                }
            }
        }
    }
}

private fun Long.minutesLeft() = this / 60_000 + 1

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
