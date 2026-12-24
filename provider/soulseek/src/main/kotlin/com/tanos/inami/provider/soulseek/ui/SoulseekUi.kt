package com.tanos.inami.provider.soulseek.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.data.FeatureDestination
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.model.SoulseekAccess
import com.tanos.inami.model.SoulseekStanding
import com.tanos.inami.provider.soulseek.ui.community.SoulseekCommunityViewModel
import com.tanos.inami.provider.soulseek.ui.community.SoulseekMessagesScreen
import com.tanos.inami.provider.soulseek.ui.community.SoulseekProfileSection
import com.tanos.inami.provider.soulseek.ui.community.SoulseekRoomScreen
import com.tanos.inami.provider.soulseek.ui.community.SoulseekSettingsPage
import com.tanos.inami.provider.soulseek.ui.community.SoulseekSharedSongsScreen
import com.tanos.inami.provider.soulseek.ui.community.SoulseekSharingScreen
import com.tanos.inami.provider.soulseek.ui.community.SoulseekThreadScreen
import com.tanos.inami.feature.shell.setup.OuterCorners
import com.tanos.inami.feature.shell.setup.SetupChoiceCard
import com.tanos.inami.feature.shell.setup.SetupFeatureLine
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.HigherQualitySongs
import com.tanos.inami.provider.ui.PeerMessages
import com.tanos.inami.provider.ui.PeerRoom
import com.tanos.inami.provider.ui.PeerSharedSongs
import com.tanos.inami.provider.ui.PeerSharing
import com.tanos.inami.provider.ui.PeerThread
import com.tanos.inami.provider.ui.ProviderNavigator
import com.tanos.inami.provider.ui.ProviderUi
import javax.inject.Inject

/** The state of Soulseek in one line, for the row in Music sources that leads to its page. */
private fun sourceLine(usage: SoulseekUsage, standing: SoulseekStanding?, account: String?): String = when {
    !usage.any -> "Off"
    standing == null -> "On"
    else -> when (standing.access) {
        SoulseekAccess.SIGNED_OUT -> "Sign in to use it"
        SoulseekAccess.SHARING_OFF -> "Locked while sharing is off"
        SoulseekAccess.STARTER -> "On · ${standing.ownSongs} of ${SoulseekStanding.SONGS_TO_SHARE} songs of your own shared"
        SoulseekAccess.OPEN -> if (account == null) "On" else "On · signed in as $account"
    }
}

internal class SoulseekUi @Inject constructor() : ProviderUi {
    override val providerId = ProviderIds.SOULSEEK
    override val order = 30

    @Composable
    override fun Overlay() {
        SoulseekPickerHost()
        val community: SoulseekCommunityViewModel = hiltViewModel()
        LifecycleStartEffect(community) {
            community.setForeground(true)
            onStopOrDispose { community.setForeground(false) }
        }
    }

    @Composable
    override fun SettingsPage() {
        SoulseekSettingsPage()
    }

    @Composable
    override fun ProfileSection(onOpen: (NavKey) -> Unit) {
        SoulseekProfileSection(onOpen)
    }

    @Composable
    override fun profileBadgeCount(): Int {
        val community: SoulseekCommunityViewModel = hiltViewModel()
        val state by community.state.collectAsStateWithLifecycle()
        return if (state.enabled && state.account != null) state.unread else 0
    }

    @Composable
    override fun ProviderSettings() {
        val viewModel: SoulseekAccountViewModel = hiltViewModel()
        val community: SoulseekCommunityViewModel = hiltViewModel()
        val usage = viewModel.usage.collectAsStateWithLifecycle().value ?: return
        val state by community.state.collectAsStateWithLifecycle()
        val health = LocalFeatureHealth.current
        SettingsNavigationRow(
            icon = Icons.Rounded.Hub,
            title = "Soulseek",
            subtitle = sourceLine(usage, state.standing, state.account),
            onClick = { health.open(FeatureDestination.SOULSEEK) },
        )
    }

    @Composable
    override fun SearchGate(modifier: Modifier, contentPadding: PaddingValues, onReady: () -> Unit): Boolean {
        val viewModel: SoulseekAccountViewModel = hiltViewModel()
        val community: SoulseekCommunityViewModel = hiltViewModel()
        val state by community.state.collectAsStateWithLifecycle()
        when (state.standing?.access) {
            SoulseekAccess.SHARING_OFF -> InamiEmptyState(
                message = "Soulseek is locked",
                icon = Icons.Rounded.Lock,
                hint = "It works because everyone gives back, and your sharing is off.",
                actionLabel = "Turn sharing on",
                onAction = {
                    community.turnSharingOn()
                    onReady()
                },
                modifier = modifier.padding(contentPadding),
            )
            SoulseekAccess.SIGNED_OUT -> {
                val account by viewModel.account.collectAsStateWithLifecycle()
                val savedUsername by viewModel.savedUsername.collectAsStateWithLifecycle()
                SoulseekSignInPanel(
                    account = account,
                    savedUsername = savedUsername,
                    onSignIn = { username, password -> viewModel.signIn(username, password, onSignedIn = onReady) },
                    modifier = modifier,
                    contentPadding = contentPadding,
                )
            }
            SoulseekAccess.STARTER, SoulseekAccess.OPEN, null -> return false
        }
        return true
    }

    @Composable
    override fun SetupCard(index: Int, count: Int) {
        val viewModel: SoulseekAccountViewModel = hiltViewModel()
        val enabled by viewModel.enabled.collectAsStateWithLifecycle()
        val account by viewModel.account.collectAsStateWithLifecycle()
        val savedUsername by viewModel.savedUsername.collectAsStateWithLifecycle()
        val motion = InamiMotion.current
        val haptic = LocalHapticController.current
        var formOpen by rememberSaveable { mutableStateOf(false) }
        var askRules by rememberSaveable { mutableStateOf(false) }
        val signedInAs = account.connectedUsername
        if (askRules) {
            LaunchedEffect(Unit) { haptic.sectionOpen() }
            SoulseekEnableDialog(
                onConfirm = {
                    askRules = false
                    viewModel.setEnabled(true)
                },
                onDismiss = { askRules = false },
            )
        }
        SetupChoiceCard(
            corners = OuterCorners.stacked(index, count),
            selected = enabled,
            icon = Icons.Rounded.Hub,
            title = "Soulseek",
            description = "A sharing network known for lossless rips and rare releases.",
            onClick = {
                when {
                    enabled -> viewModel.setEnabled(false)
                    signedInAs != null -> askRules = true
                    else -> formOpen = !formOpen
                }
            },
            extra = {
                SetupFeatureLine(Icons.Rounded.Search, "Searching Soulseek", "Files shared by other people, often FLAC")
                SetupFeatureLine(Icons.Rounded.LibraryAdd, "Lossless downloads", "And upgrades for songs you already own")
                SetupFeatureLine(Icons.Rounded.CloudUpload, "Share back", SOULSEEK_SHARING_PROMISE)
                AnimatedVisibility(
                    visible = signedInAs == null && (formOpen || account.isLoggingIn || account.status != null),
                    enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                    exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SOULSEEK_RULES.drop(1).forEach { rule ->
                            Text(rule, style = MaterialTheme.typography.bodySmall)
                        }
                        SoulseekSignInForm(
                            account = account,
                            savedUsername = savedUsername,
                            submitLabel = "Accept and sign in",
                            onSignIn = { username, password -> viewModel.signIn(username, password, enableOnSuccess = true) },
                        )
                    }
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
        entry<PeerSharing> { SoulseekSharingScreen(onNavigateUp = navigator::back, onOpenSongs = { navigator.open(PeerSharedSongs) }) }
        entry<PeerSharedSongs> { SoulseekSharedSongsScreen(onNavigateUp = navigator::back) }
        entry<PeerMessages> { SoulseekMessagesScreen(onNavigateUp = navigator::back, onOpen = navigator::open) }
        entry<PeerThread> { key -> SoulseekThreadScreen(peer = key.peer, onNavigateUp = navigator::back) }
        entry<PeerRoom> { key ->
            SoulseekRoomScreen(room = key.room, onNavigateUp = navigator::back, onOpenThread = { navigator.open(PeerThread(it)) })
        }
    }
}
