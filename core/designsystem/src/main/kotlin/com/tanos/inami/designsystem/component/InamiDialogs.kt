package com.tanos.inami.designsystem.component

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.designsystem.LocalHapticController

/**
 * Every question with two answers. A [destructive] one is red, so losing something never looks like the safe choice.
 * [onDecline] is the second button when it does more than close; [onDismiss] is also a tap outside.
 */
@Composable
fun InamiConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    icon: ImageVector,
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    dismissLabel: String = "Cancel",
    dismissEnabled: Boolean = true,
    onDecline: () -> Unit = onDismiss,
) = InamiConfirmDialog(
    title = title,
    confirmLabel = confirmLabel,
    onConfirm = onConfirm,
    onDismiss = onDismiss,
    icon = icon,
    destructive = destructive,
    confirmEnabled = confirmEnabled,
    dismissLabel = dismissLabel,
    dismissEnabled = dismissEnabled,
    onDecline = onDecline,
) {
    Text(text, Modifier.verticalScroll(rememberScrollState()))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InamiConfirmDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    icon: ImageVector,
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    dismissLabel: String = "Cancel",
    dismissEnabled: Boolean = true,
    onDecline: () -> Unit = onDismiss,
    content: @Composable () -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(icon, contentDescription = null, tint = if (destructive) colors.error else colors.primary) },
        title = { Text(title, style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = content,
        confirmButton = {
            Button(
                onClick = {
                    haptic.quickClick()
                    onConfirm()
                },
                enabled = confirmEnabled,
                shapes = ButtonDefaults.shapes(),
                colors = if (destructive) {
                    ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    haptic.quickClick()
                    onDecline()
                },
                enabled = dismissEnabled,
                shapes = ButtonDefaults.shapes(),
            ) { Text(dismissLabel) }
        },
    )
}

/** Something the person only has to know. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InamiNoticeDialog(
    title: String,
    text: String,
    onDismiss: () -> Unit,
    icon: ImageVector,
    isError: Boolean = false,
    buttonLabel: String = "OK",
) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(icon, contentDescription = null, tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) },
        title = { Text(title, style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            Button(
                onClick = {
                    haptic.quickClick()
                    onDismiss()
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text(buttonLabel) }
        },
    )
}
