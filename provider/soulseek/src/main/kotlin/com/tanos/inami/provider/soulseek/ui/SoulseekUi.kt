package com.tanos.inami.provider.soulseek.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.setup.OuterCorners
import com.tanos.inami.feature.shell.setup.SetupChoiceCard
import com.tanos.inami.feature.shell.setup.SetupFeatureLine
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.HigherQualitySongs
import com.tanos.inami.provider.ui.ProviderNavigator
import com.tanos.inami.provider.ui.ProviderUi
import javax.inject.Inject

private fun soulseekStreamingSubtitle(usage: SoulseekUsage, signedIn: Boolean): String = when {
    !usage.catalogAvailable && usage.streaming -> "Paused: turn on YouTube or SoundCloud so search has songs to play"
    !usage.catalogAvailable -> "Needs YouTube or SoundCloud on for search results"
    usage.streaming && !signedIn -> "Sign in below; until then songs play from YouTube or SoundCloud"
    else -> "Results play from a matching shared file. YouTube or SoundCloud take over if no peer sends it within 8 s"
}

internal class SoulseekUi @Inject constructor() : ProviderUi {
    override val providerId = ProviderIds.SOULSEEK
    override val order = 30

    @Composable
    override fun Overlay() {
        SoulseekPickerHost()
    }

    @Composable
    override fun ProviderSettings() {
        val viewModel: SoulseekAccountViewModel = hiltViewModel()
        val usage by viewModel.usage.collectAsStateWithLifecycle()
        val account by viewModel.account.collectAsStateWithLifecycle()
        val savedUsername by viewModel.savedUsername.collectAsStateWithLifecycle()
        val haptic = LocalHapticController.current
        val motion = InamiMotion.current
        var showEnableDialog by remember { mutableStateOf(false) }
        LaunchedEffect(showEnableDialog) { if (showEnableDialog) haptic.sectionOpen() }
        if (showEnableDialog) {
            SoulseekEnableDialog(
                onConfirm = {
                    showEnableDialog = false
                    viewModel.setEnabled(true)
                },
                onDismiss = { showEnableDialog = false },
            )
        }
        SwitchRow(
            title = "Soulseek",
            subtitle = "Search, stream and download from Soulseek",
            checked = usage.any,
            onCheckedChange = { wantOn -> if (wantOn) showEnableDialog = true else viewModel.turnOff() },
            optimistic = false,
        )
        SettingsRevealedRows(visible = usage.any) {
            SwitchRow(
                title = "Soulseek results in search",
                subtitle = "Shared files appear next to YouTube and SoundCloud results",
                checked = usage.search,
                onCheckedChange = viewModel::setEnabled,
            )
            SwitchRow(
                title = "Play songs through Soulseek",
                subtitle = soulseekStreamingSubtitle(usage, signedIn = account.connectedUsername != null),
                checked = usage.streaming,
                enabled = usage.catalogAvailable || usage.streaming,
                onCheckedChange = viewModel::setStreamingEnabled,
            )
        }
        AnimatedVisibility(
            visible = usage.any,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
        ) {
            SoulseekSettingsGroup(
                account = account,
                savedUsername = savedUsername,
                onSignIn = { username, password -> viewModel.signIn(username, password) },
                onSignOut = viewModel::signOut,
            )
        }
    }

    @Composable
    override fun SearchGate(modifier: Modifier, contentPadding: PaddingValues, onReady: () -> Unit): Boolean {
        val viewModel: SoulseekAccountViewModel = hiltViewModel()
        val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
        if (signedIn != false) return false
        val account by viewModel.account.collectAsStateWithLifecycle()
        SoulseekSignInPanel(
            state = SoulseekSignInState(signedIn = false, isSigningIn = account.isLoggingIn, error = account.status),
            onSignIn = { username, password -> viewModel.signIn(username, password, onSignedIn = onReady) },
            modifier = modifier,
            contentPadding = contentPadding,
        )
        return true
    }

    @Composable
    override fun SetupCard(index: Int, count: Int) {
        val viewModel: SoulseekAccountViewModel = hiltViewModel()
        val enabled by viewModel.enabled.collectAsStateWithLifecycle()
        val account by viewModel.account.collectAsStateWithLifecycle()
        val savedUsername by viewModel.savedUsername.collectAsStateWithLifecycle()
        val motion = InamiMotion.current
        var formOpen by rememberSaveable { mutableStateOf(false) }
        val signedInAs = account.connectedUsername
        SetupChoiceCard(
            corners = OuterCorners.stacked(index, count),
            selected = enabled,
            icon = Icons.Rounded.Hub,
            title = "Soulseek",
            description = "A sharing network known for lossless rips and rare releases.",
            onClick = {
                when {
                    enabled -> viewModel.setEnabled(false)
                    signedInAs != null -> viewModel.setEnabled(true)
                    else -> formOpen = !formOpen
                }
            },
            extra = {
                SetupFeatureLine(Icons.Rounded.Search, "Searching Soulseek", "Files shared by other people, often FLAC")
                SetupFeatureLine(Icons.Rounded.LibraryAdd, "Lossless downloads", "And upgrades for songs you already own")
                AnimatedVisibility(
                    visible = signedInAs == null && (formOpen || account.isLoggingIn || account.status != null),
                    enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                    exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
                ) {
                    SoulseekSetupSignIn(
                        signingIn = account.isLoggingIn,
                        error = account.status,
                        savedUsername = savedUsername,
                        onSignIn = { username, password -> viewModel.signIn(username, password, enableOnSuccess = true) },
                    )
                }
                if (signedInAs != null) SetupFeatureLine(Icons.Rounded.CloudDone, "Signed in as $signedInAs")
            },
        )
    }

    override fun EntryProviderScope<NavKey>.screens(navigator: ProviderNavigator) {
        entry<HigherQualitySongs> {
            HigherQualitySongsScreen(
                onNavigateUp = navigator::back,
                onOpenSettingsCategory = navigator::openSettings,
            )
        }
    }
}
