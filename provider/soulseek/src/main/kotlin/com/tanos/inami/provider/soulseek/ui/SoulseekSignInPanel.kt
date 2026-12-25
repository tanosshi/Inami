package com.tanos.inami.provider.soulseek.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.settings.SoulseekSettingsUiState

/**
 * Shown in place of Soulseek results while signed out: what Soulseek needs and why, and a sign-in that opens right in
 * the results instead of a trip to Settings. Signing in searches again with the same query.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekSignInPanel(
    account: SoulseekSettingsUiState,
    savedUsername: String,
    onSignIn: (username: String, password: String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    var formOpen by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier = modifier.fillMaxSize().imePadding(),
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "soulseek-sign-in") {
            Surface(
                shape = cardShapes.extraLargeIncreased,
                color = colors.surfaceContainerLow,
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    MorphingShapeBadge(
                        from = MaterialShapes.Cookie9Sided,
                        to = MaterialShapes.Clover4Leaf,
                        morphed = formOpen,
                        color = colors.primaryContainer,
                        modifier = Modifier.size(80.dp),
                    ) {
                        Icon(
                            Icons.Rounded.PersonOutline,
                            contentDescription = null,
                            tint = colors.onPrimaryContainer,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                    Text(
                        "Sign in to search Soulseek",
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        "Soulseek is a network of listeners who share their own music.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    AnimatedVisibility(
                        visible = !formOpen,
                        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
                    ) {
                        Button(
                            onClick = {
                                haptic.sectionOpen()
                                formOpen = true
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Login,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Text("Sign in", modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                        }
                    }
                    AnimatedVisibility(
                        visible = formOpen,
                        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
                    ) {
                        SoulseekSignInForm(
                            account = account,
                            savedUsername = savedUsername,
                            submitLabel = "Sign in and search",
                            onSignIn = onSignIn,
                        )
                    }
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            runCatching { uriHandler.openUri(SOULSEEK_RULES_URL) }
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Read the Soulseek rules") }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SoulseekSignInPanelPreview() {
    InamiTheme {
        SoulseekSignInPanel(account = SoulseekSettingsUiState(), savedUsername = "", onSignIn = { _, _ -> })
    }
}
