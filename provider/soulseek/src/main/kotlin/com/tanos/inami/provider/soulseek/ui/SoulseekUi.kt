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
import androidx.navigation3.runtime.EntryProviderBuilder
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entry
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.setup.OuterCorners
import com.tanos.inami.feature.shell.setup.SetupChoiceCard
import com.tanos.inami.feature.shell.setup.SetupFeatureLine
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.HigherQualitySongs
import com.tanos.inami.provider.ui.ProviderNavigator
import com.tanos.inami.provider.ui.ProviderUi
import javax.inject.Inject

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
        val enabled by viewModel.enabled.collectAsStateWithLifecycle()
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
            title = "Enable Soulseek Engine",
            subtitle = "Shows the Soulseek search chip and uses Soulseek for direct downloads from other users.",
            checked = enabled,
            onCheckedChange = { wantOn -> if (wantOn) showEnableDialog = true else viewModel.setEnabled(false) },
            optimistic = false,
        )
        AnimatedVisibility(
            visible = enabled,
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

    override fun EntryProviderBuilder<NavKey>.screens(navigator: ProviderNavigator) {
        entry<HigherQualitySongs> {
            HigherQualitySongsScreen(
                onNavigateUp = navigator::back,
                onOpenSettingsCategory = navigator::openSettings,
            )
        }
    }
}
