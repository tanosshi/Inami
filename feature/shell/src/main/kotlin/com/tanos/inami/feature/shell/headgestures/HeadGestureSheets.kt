package com.tanos.inami.feature.shell.headgestures

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Earbuds
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tanos.inami.playback.headgesture.BudsDevice
import com.tanos.inami.designsystem.LocalHapticController

private data class BudsModel(val name: String, val verified: Boolean)

/** GalaxyBudsClient lists these as having the motion sensor; only the Buds4 Pro was tested here. */
private val COMPATIBLE_MODELS = listOf(
    BudsModel("Galaxy Buds4 Pro", verified = true),
    BudsModel("Galaxy Buds4", verified = false),
    BudsModel("Galaxy Buds3 Pro", verified = false),
    BudsModel("Galaxy Buds3", verified = false),
    BudsModel("Galaxy Buds2 Pro", verified = false),
    BudsModel("Galaxy Buds Pro", verified = false),
    BudsModel("Galaxy Buds Live", verified = false),
)

/** True when [name] says it is one of these models. "Galaxy Buds3 FE" and "Galaxy Buds2" have no motion sensor. */
internal fun tracksHead(name: String): Boolean = COMPATIBLE_MODELS.any { model ->
    val start = name.indexOf(model.name, ignoreCase = true)
    if (start < 0) return@any false
    val rest = name.substring(start + model.name.length)
    rest.firstOrNull()?.let { it.isLetterOrDigit() || it == '+' } != true && !rest.trimStart().startsWith("FE", ignoreCase = true)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompatibleModelsSheet(onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Buds with head tracking", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                "These Galaxy Buds have the motion sensor.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            COMPATIBLE_MODELS.forEach { model ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Earbuds, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                    Text(model.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    AssistChip(
                        onClick = { haptic.quickClick(); },
                        enabled = false,
                        label = { Text(if (model.verified) "Verified" else "Should work") },
                        colors = AssistChipDefaults.assistChipColors(
                            disabledContainerColor = if (model.verified) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            disabledLabelColor = if (model.verified) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
internal fun BudsPickerDialog(
    candidates: List<BudsDevice>,
    selected: BudsDevice?,
    onSelect: (BudsDevice) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose your buds") },
        text = {
            Column(Modifier.selectableGroup()) {
                candidates.forEach { device ->
                    val checked = device.address == selected?.address
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = checked, role = Role.RadioButton, onClick = { haptic.quickClick(); onSelect(device) })
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = checked, onClick = null)
                        Column(Modifier.weight(1f)) {
                            Text(device.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                listOfNotNull(
                                    "Connected".takeIf { device.audioConnected },
                                    "Head tracking".takeIf { device.advertisesService },
                                ).joinToString(" · ").ifEmpty { "Paired" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Close") }
        },
    )
}
