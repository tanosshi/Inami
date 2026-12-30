package com.tanos.inami.feature.shell.headgestures

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Earbuds
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R

internal fun isSamsungPhone(): Boolean = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

internal fun openSoundEffectsSettings(context: Context) {
    fun panel(targetPackage: String?) = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
        .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        .setPackage(targetPackage)
    // Samsung's own panel first, so a third-party equalizer can't answer instead.
    for (intent in listOf(panel(SAMSUNG_SOUND_EFFECTS_PACKAGE), panel(null), Intent(Settings.ACTION_SOUND_SETTINGS))) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) {
        }
    }
}

@Composable
internal fun ConnectWarningDialog(
    onOpenSoundSettings: () -> Unit,
    onConnect: (dontShowAgain: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var dontShowAgain by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Earbuds, contentDescription = null) },
        title = { Text(stringResource(R.string.head_your_galaxy_buds_app_will_disconnect), style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    buildAnnotatedString {
                        append("While it's disconnected, your phone's own sound effects apply to your buds. If Dolby Atmos or a custom Equalizer is on under ")
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append("Sound quality and effects") }
                        append(", music will sound different. Turn them off (Equalizer → Normal) to keep your usual sound. ")
                        append("Restart the Galaxy Buds app afterwards to reconnect it.")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
                        onOpenSoundSettings()
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.head_open_sound_quality_and_effects), modifier = Modifier.padding(start = 8.dp))
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = dontShowAgain,
                            role = Role.Checkbox,
                            onValueChange = {
                                haptic.toggleSwitch()
                                dontShowAgain = it
                            },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = dontShowAgain, onCheckedChange = null)
                    Text(stringResource(R.string.head_dont_show_again), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConnect(dontShowAgain) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.head_connect_anyway)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
        },
    )
}

private const val SAMSUNG_SOUND_EFFECTS_PACKAGE = "com.sec.android.app.soundalive"
