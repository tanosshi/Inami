package com.tanos.inami.feature.shell.setup

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.settings.SOULSEEK_RULES
import com.tanos.inami.feature.shell.settings.SOULSEEK_RULES_URL
import com.tanos.inami.model.AppSettings

@Composable
internal fun SetupEnginesPage(
    settings: AppSettings,
    viewModel: SetupViewModel,
    modifier: Modifier = Modifier,
) {
    val ytDlpUpdating by viewModel.ytDlpUpdating.collectAsStateWithLifecycle()
    val soulseekAccount by viewModel.soulseekAccount.collectAsStateWithLifecycle()
    val soulseek by viewModel.soulseek.collectAsStateWithLifecycle()
    val signedInAs = soulseek.signedInAs ?: soulseekAccount
    var soulseekFormOpen by rememberSaveable { mutableStateOf(false) }
    val motion = InamiMotion.current

    SetupPageLayout(
        page = SetupPage.ENGINES,
        title = "Find music beyond your library",
        subtitle = "Turn on the engines you want. Pick one, several or none, and change it later in Settings › Providers.",
        modifier = modifier,
    ) {
        SetupSegmentedColumn {
            SetupChoiceCard(
                corners = OuterCorners.stacked(0, 3),
                selected = settings.streamingEnabled,
                icon = Icons.Rounded.SmartDisplay,
                title = "YouTube Music",
                description = "The biggest catalog, with music videos and live versions.",
                onClick = { viewModel.setYouTube(!settings.streamingEnabled) },
                extra = {
                    SetupFeatureLine(Icons.Rounded.Search, "Searching YouTube", "Songs, albums and artists in one search")
                    SetupFeatureLine(Icons.Rounded.PlayArrow, "Streaming", "Play anything without downloading it first")
                    SetupFeatureLine(Icons.Rounded.Download, "Downloads", "Save songs to your library as MP3")
                    AnimatedVisibility(
                        visible = settings.streamingEnabled,
                        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
                    ) {
                        EngineStatus(updating = ytDlpUpdating, version = settings.ytDlpVersion)
                    }
                },
            )
            SetupChoiceCard(
                corners = OuterCorners.stacked(1, 3),
                selected = settings.soundCloudSearchEnabled,
                icon = Icons.Rounded.Cloud,
                title = "SoundCloud",
                description = "Independent artists, remixes and DJ sets.",
                onClick = { viewModel.setSoundCloud(!settings.soundCloudSearchEnabled) },
                extra = {
                    SetupFeatureLine(Icons.Rounded.Search, "Searching SoundCloud", "Its own search chip next to YouTube")
                    SetupFeatureLine(Icons.Rounded.PlayArrow, "Streaming", "No account or API key needed")
                },
            )
            SetupChoiceCard(
                corners = OuterCorners.stacked(2, 3),
                selected = settings.soulseekSearchEnabled,
                icon = Icons.Rounded.Hub,
                title = "Soulseek",
                description = "A sharing network known for lossless rips and rare releases.",
                onClick = {
                    when {
                        settings.soulseekSearchEnabled -> viewModel.setSoulseek(false)
                        signedInAs != null -> viewModel.setSoulseek(true)
                        else -> soulseekFormOpen = !soulseekFormOpen
                    }
                },
                extra = {
                    SetupFeatureLine(Icons.Rounded.Search, "Searching Soulseek", "Files shared by other people, often FLAC")
                    SetupFeatureLine(Icons.Rounded.LibraryAdd, "Lossless downloads", "And upgrades for songs you already own")
                    AnimatedVisibility(
                        visible = signedInAs == null && (soulseekFormOpen || soulseek.signingIn || soulseek.error != null),
                        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
                    ) {
                        SoulseekSignIn(
                            signingIn = soulseek.signingIn,
                            error = soulseek.error,
                            savedUsername = settings.soulseekUsername,
                            onSignIn = viewModel::signInSoulseek,
                        )
                    }
                    if (signedInAs != null) {
                        SetupFeatureLine(Icons.Rounded.CloudDone, "Signed in as $signedInAs")
                    }
                },
            )
        }
        AnimatedVisibility(
            visible = settings.streamingEnabled || settings.soundCloudSearchEnabled || settings.soulseekSearchEnabled,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            SetupNote(
                icon = Icons.Rounded.Info,
                text = "Inami hosts no music. You're responsible for what you search, stream and download being legal where you live.",
            )
        }
    }
}

@Composable
private fun EngineStatus(updating: Boolean, version: String?) {
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = updating,
        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
        label = "setupEngineStatus",
    ) { busy ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (busy) {
                LoadingIndicator(modifier = Modifier.size(24.dp))
                Text("Updating the streaming engine", style = MaterialTheme.typography.labelLarge)
            } else {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    if (version != null) "Streaming engine $version is ready" else "The streaming engine updates in the background",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun SoulseekSignIn(
    signingIn: Boolean,
    error: String?,
    savedUsername: String,
    onSignIn: (String, String) -> Unit,
) {
    val haptic = LocalHapticController.current
    val uriHandler = LocalUriHandler.current
    var username by rememberSaveable { mutableStateOf(savedUsername) }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    val submit = {
        haptic.quickClick()
        onSignIn(username, password)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SOULSEEK_RULES.forEach { rule ->
            Text("•  $rule", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { uriHandler.openUri(SOULSEEK_RULES_URL) }, shapes = ButtonDefaults.shapes()) {
            Text("Read the Soulseek rules")
        }
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            singleLine = true,
            enabled = !signingIn,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            singleLine = true,
            enabled = !signingIn,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showPassword) "Hide password" else "Show password",
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            error ?: "A name nobody uses yet creates a free account.",
            style = MaterialTheme.typography.bodySmall,
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = submit,
            enabled = !signingIn && username.isNotBlank() && password.isNotEmpty(),
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            AnimatedContent(targetState = signingIn, label = "setupSoulseekSignIn") { busy ->
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LoadingIndicator(modifier = Modifier.size(20.dp), color = LocalContentColor.current)
                        Text("Signing in")
                    }
                } else {
                    Text("Sign in and turn on")
                }
            }
        }
    }
}
