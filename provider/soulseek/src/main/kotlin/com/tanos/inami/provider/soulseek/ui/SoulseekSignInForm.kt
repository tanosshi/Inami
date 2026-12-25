package com.tanos.inami.provider.soulseek.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.settings.SoulseekSettingsUiState

internal const val SOULSEEK_SHARING_PROMISE =
    "Good-quality songs you download are shared with others until you share 5 songs of your own."

/** The one way to sign in to Soulseek, used by its settings page, the setup guide and search. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekSignInForm(
    account: SoulseekSettingsUiState,
    savedUsername: String,
    submitLabel: String,
    onSignIn: (username: String, password: String) -> Unit,
    modifier: Modifier = Modifier,
    onCancel: (() -> Unit)? = null,
) {
    var username by rememberSaveable(savedUsername) { mutableStateOf(savedUsername) }
    var password by remember { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val focus = LocalFocusManager.current
    val busy = account.isLoggingIn
    val error = account.status.takeUnless { busy }
    val canSubmit = username.isNotBlank() && password.isNotEmpty() && !busy
    val submit = {
        if (canSubmit) {
            haptic.quickClick()
            focus.clearFocus()
            onSignIn(username.trim(), password)
        }
    }
    LaunchedEffect(error) { if (error != null) haptic.elasticBounce() }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            singleLine = true,
            enabled = !busy,
            isError = error != null,
            shape = cardShapes.large,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            singleLine = true,
            enabled = !busy,
            isError = error != null,
            shape = cardShapes.large,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                InamiTooltip(if (showPassword) "Hide password" else "Show password") {
                    IconButton(onClick = { showPassword = !showPassword }, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showPassword) "Hide password" else "Show password",
                        )
                    }
                }
            },
            supportingText = {
                if (error == null) {
                    Text("The account you use in SoulseekQt or Nicotine+")
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(error)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = LocalContentColor.current, modifier = Modifier.size(20.dp))
            Text(SOULSEEK_SHARING_PROMISE, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onCancel != null) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        onCancel()
                    },
                    enabled = !busy,
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Cancel") }
            }
            Button(onClick = submit, enabled = canSubmit || busy, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                AnimatedContent(busy, transitionSpec = InamiMotion.current.crossfade(), label = "soulseekSignIn") { signingIn ->
                    if (signingIn) {
                        LoadingIndicator(color = LocalContentColor.current, modifier = Modifier.size(24.dp))
                    } else {
                        Text(submitLabel)
                    }
                }
            }
        }
        NoAccountHelp()
    }
}

/** Inami can't create accounts, so it says where one comes from instead of leaving people at an empty form. */
@Composable
private fun NoAccountHelp() {
    val haptic = LocalHapticController.current
    val uriHandler = LocalUriHandler.current
    val motion = InamiMotion.current
    var open by rememberSaveable { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton(
            onClick = {
                if (open) haptic.sectionClose() else haptic.sectionOpen()
                open = !open
            },
            shapes = ButtonDefaults.shapes(),
        ) { Text("I don't have an account") }
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                Text(
                    "Inami can't create one for you. Accounts are made in SoulseekQt or Nicotine+: sign in there with a " +
                        "new name and password, then use the same ones here.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ACCOUNT_LINKS.forEach { (label, url) ->
                        LinkChip(label) {
                            haptic.quickClick()
                            runCatching { uriHandler.openUri(url) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LinkChip(label: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        trailingIcon = {
            Icon(
                Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "Opens the browser",
                modifier = Modifier.size(AssistChipDefaults.IconSize),
            )
        },
    )
}

private val ACCOUNT_LINKS = listOf(
    "SoulseekQt" to SOULSEEK_CLIENT_URL,
    "Nicotine+" to "https://nicotine-plus.org",
)
