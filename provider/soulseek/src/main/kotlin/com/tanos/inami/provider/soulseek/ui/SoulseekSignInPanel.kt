package com.tanos.inami.provider.soulseek.ui

import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController

/**
 * Shown in place of Soulseek results while signed out: what Soulseek needs and why, and a sign-in that opens right in
 * the results instead of a trip to Settings. Signing in searches again with the same query.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekSignInPanel(
    state: SoulseekSignInState,
    onSignIn: (username: String, password: String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    var formOpen by rememberSaveable { mutableStateOf(false) }
    val motion = InamiMotion.current
    LazyColumn(
        modifier = modifier.fillMaxSize().imePadding(),
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "soulseek-sign-in") {
            Surface(
                shape = MaterialTheme.shapes.extraLargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                ) {
                    SignInBadge(animate = motion.enabled)
                    Text(
                        "Sign in to search Soulseek",
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        "Soulseek is a network of listeners sharing their own music. Sign in with the account you use " +
                            "in your Soulseek client to search it here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    AnimatedContent(
                        targetState = formOpen,
                        transitionSpec = {
                            (fadeIn(motion.effects()) + expandVertically(motion.spatial())) togetherWith
                                (fadeOut(motion.effects()) + shrinkVertically(motion.spatial()))
                        },
                        label = "Soulseek sign-in form",
                    ) { open ->
                        if (open) {
                            SignInForm(state = state, onSignIn = onSignIn)
                        } else {
                            OpenFormButton(onClick = { formOpen = true })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SignInBadge(animate: Boolean) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(bottom = 4.dp).size(88.dp)) {
        val shape = MaterialShapes.Cookie9Sided.toShape()
        val color = MaterialTheme.colorScheme.primaryContainer
        if (animate) {
            // Read only while drawing, so the slow turn never recomposes the panel.
            val turn = rememberInfiniteTransition(label = "Soulseek badge").animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(BADGE_TURN_MS, easing = LinearEasing), RepeatMode.Restart),
                label = "Soulseek badge turn",
            )
            Box(Modifier.matchParentSize().graphicsLayer { rotationZ = turn.value }.background(color, shape))
        } else {
            Box(Modifier.matchParentSize().background(color, shape))
        }
        Icon(
            Icons.Rounded.PersonOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(40.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OpenFormButton(onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    FilledTonalButton(
        onClick = {
            haptic.quickClick()
            onClick()
        },
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.padding(top = 8.dp),
    ) {
        Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Text("Sign in", modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SignInForm(
    state: SoulseekSignInState,
    onSignIn: (username: String, password: String) -> Unit,
) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val focus = LocalFocusManager.current
    val canSubmit = username.isNotBlank() && password.isNotEmpty() && !state.isSigningIn
    val submit = {
        if (canSubmit) {
            haptic.quickClick()
            focus.clearFocus()
            onSignIn(username, password)
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            singleLine = true,
            enabled = !state.isSigningIn,
            shape = MaterialTheme.shapes.large,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            singleLine = true,
            enabled = !state.isSigningIn,
            shape = MaterialTheme.shapes.large,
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
            modifier = Modifier.fillMaxWidth(),
        )
        AnimatedVisibility(visible = state.error != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.large)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    state.error.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        Button(
            onClick = submit,
            enabled = canSubmit,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            AnimatedContent(targetState = state.isSigningIn, label = "Soulseek sign-in progress") { signingIn ->
                if (signingIn) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LoadingIndicator(modifier = Modifier.size(20.dp))
                        Text("Signing in…")
                    }
                } else {
                    Text("Sign in and search")
                }
            }
        }
        RulesAgreement()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RulesAgreement() {
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticController.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            "Signing in means following the Soulseek rules, and sharing music back from your Soulseek client.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(
            onClick = {
                haptic.quickClick()
                uriHandler.openUri(SOULSEEK_RULES_URL)
            },
            shapes = ButtonDefaults.shapes(),
        ) {
            Text("Read the Soulseek rules")
        }
    }
}

private const val BADGE_TURN_MS = 24_000

@Preview(showBackground = true)
@Composable
private fun SoulseekSignInPanelPreview() {
    InamiTheme {
        SoulseekSignInPanel(state = SoulseekSignInState(signedIn = false), onSignIn = { _, _ -> })
    }
}

internal data class SoulseekSignInState(
    val signedIn: Boolean = true,
    val isSigningIn: Boolean = false,
    val error: String? = null,
)
