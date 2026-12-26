package com.tanos.inami.feature.library.servers

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShapes

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ServerSignInSheet(
    state: ServerSignIn,
    onSignIn: (address: String, username: String, password: String, allowUnencrypted: Boolean) -> Unit,
    onEdited: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val focus = LocalFocusManager.current
    val motion = InamiMotion.current
    var address by rememberSaveable { mutableStateOf(state.server?.url.orEmpty()) }
    var username by rememberSaveable { mutableStateOf(state.server?.username.orEmpty()) }
    // Not saved: a password has no place in the saved state of an activity.
    val password = remember { TextFieldState() }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    val problem = state.problem.takeUnless { state.needsConsent }
    val wrongPassword = problem?.failure == MusicServerFailure.WRONG_PASSWORD
    val canSubmit = address.isNotBlank() && username.isNotBlank() && !state.busy
    // Allowed once per address: a mistyped password must not bring the question back.
    var allowedAddress by rememberSaveable { mutableStateOf<String?>(null) }
    val submit = { allowUnencrypted: Boolean ->
        if (canSubmit) {
            haptic.quickClick()
            focus.clearFocus()
            if (allowUnencrypted) allowedAddress = address
            onSignIn(address.trim(), username.trim(), password.text.toString(), allowedAddress == address)
        }
    }
    LaunchedEffect(state.problem) { if (state.problem != null) haptic.elasticBounce() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        RevealColumn(
            spacing = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Text(
                if (state.server == null) "Add your server" else "Sign in to ${state.server.name}",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Text(
                "Works with Navidrome, Jellyfin and other Subsonic servers. Inami finds out which one it is.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = address,
                onValueChange = {
                    address = it
                    onEdited()
                },
                label = { Text("Address") },
                placeholder = { Text("192.168.1.20:4533") },
                singleLine = true,
                enabled = !state.busy,
                isError = problem != null && !wrongPassword,
                shape = cardShapes.large,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = username,
                onValueChange = {
                    username = it
                    onEdited()
                },
                label = { Text("Username") },
                singleLine = true,
                enabled = !state.busy,
                isError = wrongPassword,
                shape = cardShapes.large,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
            )
            OutlinedSecureTextField(
                state = password,
                label = { Text("Password") },
                enabled = !state.busy,
                isError = wrongPassword,
                shape = cardShapes.large,
                textObfuscationMode = if (showPassword) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                onKeyboardAction = { submit(false) },
                trailingIcon = {
                    val label = if (showPassword) "Hide password" else "Show password"
                    InamiTooltip(label) {
                        IconButton(onClick = { showPassword = !showPassword }, shapes = IconButtonDefaults.shapes()) {
                            Icon(if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = label)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
            )
            AnimatedVisibility(
                visible = state.problem != null,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                rememberLastShown(state.problem)?.let { ProblemCard(it) }
            }
            Button(
                onClick = { submit(state.needsConsent) },
                enabled = canSubmit || state.busy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val label = if (state.needsConsent) "Connect anyway" else "Sign in"
                AnimatedContent(label.takeUnless { state.busy }, transitionSpec = motion.crossfade(), label = "serverSignIn") { shown ->
                    if (shown == null) {
                        LoadingIndicator(color = LocalContentColor.current, modifier = Modifier.size(24.dp))
                    } else {
                        Text(shown)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProblemCard(problem: ServerProblem) {
    val unencrypted = problem.failure == MusicServerFailure.NOT_ENCRYPTED
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = cardShapes.large,
        color = if (unencrypted) colors.tertiaryContainer else colors.errorContainer,
        contentColor = if (unencrypted) colors.onTertiaryContainer else colors.onErrorContainer,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(if (unencrypted) Icons.Rounded.LockOpen else Icons.Rounded.ErrorOutline, contentDescription = null)
            RevealColumn(spacing = 4.dp, modifier = Modifier.weight(1f)) {
                if (unencrypted) Text("This connection is not encrypted", style = MaterialTheme.typography.titleSmallEmphasized)
                Text(
                    if (unencrypted) {
                        "Anyone on the same network could read your password and see what you play. " +
                            "That is usually fine at home, but not on public Wi-Fi."
                    } else {
                        problem.message
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
