package com.tanos.inami.feature.shell.settings.backup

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BackupButtonGroup(onBackUp: () -> Unit, onRestore: () -> Unit) {
    val haptic = LocalHapticController.current
    val backUpInteraction = remember { MutableInteractionSource() }
    val restoreInteraction = remember { MutableInteractionSource() }
    val backUp = {
        haptic.quickClick()
        onBackUp()
    }
    val restore = {
        haptic.quickClick()
        onRestore()
    }
    ButtonGroup(
        overflowIndicator = { menuState -> ButtonGroupDefaults.OverflowIndicator(menuState) },
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        customItem(
            buttonGroupContent = {
                Button(
                    onClick = backUp,
                    shapes = ButtonDefaults.shapes(),
                    interactionSource = backUpInteraction,
                    modifier = Modifier.weight(1f).animateWidth(backUpInteraction),
                ) { BackupButtonLabel(Icons.Filled.FileUpload, stringResource(R.string.settings_back_up)) }
            },
            menuContent = { menuState ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.settings_back_up)) },
                    leadingIcon = { Icon(Icons.Filled.FileUpload, contentDescription = null) },
                    onClick = {
                        menuState.dismiss()
                        backUp()
                    },
                )
            },
        )
        customItem(
            buttonGroupContent = {
                FilledTonalButton(
                    onClick = restore,
                    shapes = ButtonDefaults.shapes(),
                    interactionSource = restoreInteraction,
                    modifier = Modifier.weight(1f).animateWidth(restoreInteraction),
                ) { BackupButtonLabel(Icons.Filled.FileDownload, stringResource(R.string.settings_restore)) }
            },
            menuContent = { menuState ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.settings_restore)) },
                    leadingIcon = { Icon(Icons.Filled.FileDownload, contentDescription = null) },
                    onClick = {
                        menuState.dismiss()
                        restore()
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
