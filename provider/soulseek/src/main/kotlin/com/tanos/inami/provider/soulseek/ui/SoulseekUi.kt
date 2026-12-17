package com.tanos.inami.provider.soulseek.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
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
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.provider.soulseek.share.SharePhase
import com.tanos.inami.provider.soulseek.share.ShareState
import com.tanos.inami.provider.soulseek.ui.community.SoulseekCommunityViewModel
import com.tanos.inami.provider.soulseek.ui.community.SoulseekMessagesScreen
import com.tanos.inami.provider.soulseek.ui.community.SoulseekProfileSection
import com.tanos.inami.provider.soulseek.ui.community.SoulseekRoomScreen
import com.tanos.inami.provider.soulseek.ui.community.SoulseekSettingsPage
import com.tanos.inami.provider.soulseek.ui.community.SoulseekSharedSongsScreen
import com.tanos.inami.provider.soulseek.ui.community.SoulseekSharingScreen
import com.tanos.inami.provider.soulseek.ui.community.SoulseekThreadScreen
import com.tanos.inami.provider.soulseek.ui.community.SoulseekUnlockRow
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.setup.OuterCorners
import com.tanos.inami.feature.shell.setup.SetupChoiceCard
import com.tanos.inami.feature.shell.setup.SetupFeatureLine
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.HigherQualitySongs
import com.tanos.inami.provider.ui.LocalOpenProviderRoute
import com.tanos.inami.provider.ui.PeerMessages
import com.tanos.inami.provider.ui.PeerRoom
import com.tanos.inami.provider.ui.PeerSharedSongs
import com.tanos.inami.provider.ui.PeerSharing
import com.tanos.inami.provider.ui.PeerThread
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
        val usage by viewModel.usage.collectAsStateWithLifecycle()
        val account by viewModel.account.collectAsStateWithLifecycle()
        val savedUsername by viewModel.savedUsername.collectAsStateWithLifecycle()
        val community: SoulseekCommunityViewModel = hiltViewModel()
        val communityState by community.state.collectAsStateWithLifecycle()
        val unlocked = communityState.unlocked
        val openRoute = LocalOpenProviderRoute.current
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
            subtitle = if (unlocked || usage.any) {
                "Search, stream and download from Soulseek"
            } else {
                "Share at least ${ShareState.MIN_SHARED_FILES} files to unlock"
            },
            checked = usage.any,
            enabled = unlocked || usage.any,
            onCheckedChange = { wantOn -> if (wantOn) showEnableDialog = true else viewModel.turnOff() },
            optimistic = false,
        )
        SoulseekUnlockRow(
            visible = !unlocked,
            share = communityState.share,
            sharingOn = communityState.sharingOn,
            onShare = {
                haptic.quickClick()
                openRoute(PeerSharing)
            },
        )
        SettingsRevealedRows(visible = usage.any) {
            SwitchRow(
                title = "Soulseek results in search",
                subtitle = "Shared files appear next to YouTube and SoundCloud results",
                checked = usage.search,
                enabled = unlocked || usage.search,
                onCheckedChange = viewModel::setEnabled,
            )
            SwitchRow(
                title = "Play songs through Soulseek",
                subtitle = soulseekStreamingSubtitle(usage, signedIn = account.connectedUsername != null),
                checked = usage.streaming,
                enabled = (usage.catalogAvailable && unlocked) || usage.streaming,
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
        val community: SoulseekCommunityViewModel = hiltViewModel()
        val communityState by community.state.collectAsStateWithLifecycle()
        if (signedIn == true && !communityState.unlocked && communityState.share.phase != SharePhase.SCANNING) {
            val openRoute = LocalOpenProviderRoute.current
            InamiEmptyState(
                message = "Share to search Soulseek",
                icon = Icons.Rounded.CloudUpload,
                hint = "Soulseek works because everyone gives back. Share at least ${ShareState.MIN_SHARED_FILES} songs " +
                    "and search unlocks.",
                actionLabel = "Share files",
                onAction = { openRoute(PeerSharing) },
                modifier = modifier.padding(contentPadding),
            )
            return true
        }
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
                SetupFeatureLine(
                    Icons.Rounded.CloudUpload,
                    "Share back",
                    "Unlocks once you share ${ShareState.MIN_SHARED_FILES} songs from Profile, Sharing",
                )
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
        entry<PeerSharing> { SoulseekSharingScreen(onNavigateUp = navigator::back, onOpenSongs = { navigator.open(PeerSharedSongs) }) }
        entry<PeerSharedSongs> { SoulseekSharedSongsScreen(onNavigateUp = navigator::back) }
        entry<PeerMessages> { SoulseekMessagesScreen(onNavigateUp = navigator::back, onOpen = navigator::open) }
        entry<PeerThread> { key -> SoulseekThreadScreen(peer = key.peer, onNavigateUp = navigator::back) }
        entry<PeerRoom> { key ->
            SoulseekRoomScreen(room = key.room, onNavigateUp = navigator::back, onOpenThread = { navigator.open(PeerThread(it)) })
        }
    }
}
