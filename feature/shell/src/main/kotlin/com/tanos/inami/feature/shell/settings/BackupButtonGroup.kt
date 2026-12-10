package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BackupButtonGroup(onExport: () -> Unit, onImport: () -> Unit) {
    val haptic = LocalHapticController.current
    val exportInteraction = remember { MutableInteractionSource() }
    val importInteraction = remember { MutableInteractionSource() }
    val export = {
        haptic.quickClick()
        onExport()
    }
    val import = {
        haptic.quickClick()
        onImport()
    }
    ButtonGroup(
        overflowIndicator = { menuState -> ButtonGroupDefaults.OverflowIndicator(menuState) },
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        customItem(
            buttonGroupContent = {
                Button(
                    onClick = export,
                    shapes = ButtonDefaults.shapes(),
                    interactionSource = exportInteraction,
                    modifier = Modifier.weight(1f).animateWidth(exportInteraction),
                ) { BackupButtonLabel(Icons.Filled.FileUpload, "Export") }
            },
            menuContent = { menuState ->
                DropdownMenuItem(
                    text = { Text("Export") },
                    leadingIcon = { Icon(Icons.Filled.FileUpload, contentDescription = null) },
                    onClick = {
                        menuState.dismiss()
                        export()
                    },
                )
            },
        )
        customItem(
            buttonGroupContent = {
                FilledTonalButton(
                    onClick = import,
                    shapes = ButtonDefaults.shapes(),
                    interactionSource = importInteraction,
                    modifier = Modifier.weight(1f).animateWidth(importInteraction),
                ) { BackupButtonLabel(Icons.Filled.FileDownload, "Import") }
            },
            menuContent = { menuState ->
                DropdownMenuItem(
                    text = { Text("Import") },
                    leadingIcon = { Icon(Icons.Filled.FileDownload, contentDescription = null) },
                    onClick = {
                        menuState.dismiss()
                        import()
                    },
                )
            },
        )
    }
}

@Composable
private fun BackupButtonLabel(icon: ImageVector, text: String) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    Text(text)
}
