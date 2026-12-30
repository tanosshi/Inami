package com.tanos.inami.feature.shell.activity

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.Slider
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal enum class ActivityMuteDuration(val label: String, val durationMs: Long?) {
    HALF_HOUR("30 minutes", 30 * 60_000L),
    HOUR("1 hour", 60 * 60_000L),
    TWO_HOURS("2 hours", 2 * 60 * 60_000L),
    DAY("1 day", 24 * 60 * 60_000L),
    WEEK("1 week", 7 * 24 * 60 * 60_000L),
    FOREVER("Indefinitely", null),
    ;

    fun untilFrom(nowMs: Long): Long = durationMs?.let { nowMs + it } ?: Long.MAX_VALUE
}

internal fun activityMuteSummary(untilMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (untilMs == Long.MAX_VALUE) return "Muted until you unmute it"
    val sameDay = untilMs - nowMs < 20 * 60 * 60_000L
    val format = if (sameDay) DateFormat.getTimeInstance(DateFormat.SHORT) else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    return "Muted until ${format.format(Date(untilMs))}"
}

@Composable
internal fun rememberActivityMuted(untilMs: Long): Boolean {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(untilMs) {
        now = System.currentTimeMillis()
        if (untilMs <= now || untilMs == Long.MAX_VALUE) return@LaunchedEffect
        delay(untilMs - now)
        now = System.currentTimeMillis()
    }
    return untilMs > now
}

@Composable
internal fun ActivityMuteDialog(onMute: (untilMs: Long) -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val options = ActivityMuteDuration.entries
    var position by rememberSaveable { mutableFloatStateOf(ActivityMuteDuration.HOUR.ordinal.toFloat()) }
    val selected = options[position.roundToInt().coerceIn(0, options.lastIndex)]
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.NotificationsOff, contentDescription = null) },
        title = { Text("Mute background activity", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AnimatedContent(
                    targetState = selected,
                    transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                    label = "activityMuteLabel",
                    modifier = Modifier.fillMaxWidth(),
                ) { option ->
                    Text(
                        option.label,
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Slider(
                    value = position,
                    onValueChange = { value ->
                        if (value.roundToInt() != position.roundToInt()) haptic.quickClick()
                        position = value
                    },
                    onValueChangeFinished = { position = position.roundToInt().toFloat() },
                    valueRange = 0f..options.lastIndex.toFloat(),
                    steps = options.size - 2,
                    modifier = Modifier.semantics { stateDescription = selected.label },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(options.first().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(options.last().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            FilledTonalButton(
                onClick = {
                    haptic.quickClick()
                    onMute(selected.untilFrom(System.currentTimeMillis()))
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text("Mute") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}
