package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.DEFAULT_YT_DLP_CUSTOM_ARGUMENTS

/**
 * Extra yt-dlp flags, an advanced setting most people never touch: a row that shows the flags in use, opening into a
 * full-width editor so long flags never wrap mid-word beside cramped buttons.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun YtDlpCustomFlagsRow(value: String, onValueChange: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var showResetConfirmation by rememberSaveable { mutableStateOf(false) }
    var draft by remember(value) { mutableStateOf(value) }
    val validationError = remember(draft) { ytDlpArgumentsError(draft) }
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val chevronTurn by animateFloatAsState(if (expanded) 180f else 0f, motion.spatial(), label = "yt-dlp flags chevron")

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShapes.medium)
                .then(searchTargetModifier(TITLE, cardShapes.medium))
                .clickable {
                    haptic.quickClick()
                    expanded = !expanded
                },
        ) {
            SettingsRowIcon(title = TITLE, icon = Icons.Filled.Terminal)
            Column(modifier = Modifier.weight(1f)) {
                Text(TITLE, style = MaterialTheme.typography.bodyLarge)
                Text(
                    value.ifBlank { stringResource(R.string.settings_none_yt_dlp_runs_as_it_comes) },
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = if (value.isBlank()) FontFamily.Default else FontFamily.Monospace,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) stringResource(R.string.settings_hide_the_flag_editor) else stringResource(R.string.settings_edit_the_flags),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = chevronTurn },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 16.dp),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(stringResource(R.string.settings_flags)) },
                    placeholder = { Text(DEFAULT_YT_DLP_CUSTOM_ARGUMENTS) },
                    isError = validationError != null,
                    supportingText = {
                        Text(validationError ?: stringResource(R.string.settings_applied_to_every_stream_and_download_once))
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    shape = cardShapes.large,
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            showResetConfirmation = true
                        },
                        enabled = value != DEFAULT_YT_DLP_CUSTOM_ARGUMENTS || draft != value,
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(R.string.settings_reset_to_defaults)) }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            haptic.quickClick()
                            onValueChange(draft.trim())
                        },
                        enabled = validationError == null && draft.trim() != value,
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(R.string.settings_apply)) }
                }
            }
        }
    }

    if (showResetConfirmation) {
        AlertDialog(
            onDismissRequest = { showResetConfirmation = false },
            title = { Text(stringResource(R.string.settings_reset_custom_yt_dlp_flags)) },
            text = { Text(stringResource(R.string.settings_your_flags_are_replaced_with_the_defaults, DEFAULT_YT_DLP_CUSTOM_ARGUMENTS)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        draft = DEFAULT_YT_DLP_CUSTOM_ARGUMENTS
                        onValueChange(DEFAULT_YT_DLP_CUSTOM_ARGUMENTS)
                        showResetConfirmation = false
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.settings_reset)) }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmation = false }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.shell_cancel))
                }
            },
        )
    }
}

private const val TITLE = "Custom yt-dlp flags"

internal fun ytDlpArgumentsError(value: String): String? = runCatching {
    val tokens = mutableListOf<String>()
    val current = StringBuilder()
    var quote: Char? = null
    var escaping = false
    value.forEach { char ->
        when {
            escaping -> { current.append(char); escaping = false }
            char == '\\' && quote == '"' -> escaping = true
            quote != null && char == quote -> quote = null
            quote == null && (char == '\'' || char == '"') -> quote = char
            quote == null && char.isWhitespace() -> if (current.isNotEmpty()) { tokens += current.toString(); current.clear() }
            else -> current.append(char)
        }
    }
    require(quote == null) { "Close the quoted argument" }
    if (current.isNotEmpty()) tokens += current.toString()
    val forbidden = setOf("--exec", "--exec-before-download", "--output", "-o", "--paths", "-P", "--config-locations")
    require(tokens.none { it.substringBefore('=') in forbidden }) { "File, output, config and command flags are managed by Inami" }
    require(tokens.none { it.startsWith("http://") || it.startsWith("https://") }) { "URLs are not allowed in custom flags" }
}.exceptionOrNull()?.message
