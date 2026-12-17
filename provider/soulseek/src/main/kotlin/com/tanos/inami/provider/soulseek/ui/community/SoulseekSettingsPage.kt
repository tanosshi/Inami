package com.tanos.inami.provider.soulseek.ui.community

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.provider.soulseek.presence.PresencePhase
import com.tanos.inami.provider.soulseek.share.ShareState
import com.tanos.inami.provider.ui.LocalOpenProviderRoute
import com.tanos.inami.provider.ui.PeerMessages
import com.tanos.inami.provider.ui.PeerSharedSongs
import com.tanos.inami.provider.ui.PeerSharing

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekSettingsPage(viewModel: SoulseekCommunityViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val openRoute = LocalOpenProviderRoute.current
    val haptic = LocalHapticController.current
    val open = { key: NavKey ->
        haptic.quickClick()
        openRoute(key)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        StandingCard(state, onShare = { open(PeerSharing) })
        SegmentedListHeader("Your share")
        NavRow(
            index = 0,
            count = 2,
            title = "Sharing",
            supporting = "Folders, upload limits and who is downloading",
            icon = Icons.Rounded.CloudUpload,
            shape = MaterialShapes.Square.toShape(),
            onClick = { open(PeerSharing) },
            badgeCount = state.activeUploads,
        )
        NavRow(
            index = 1,
            count = 2,
            title = "Shared songs",
            supporting = when {
                state.share.files + state.share.skipped + state.share.excluded == 0 -> "Pick a folder in Sharing first"
                else -> buildString {
                    append("${formatCount(state.share.files)} shared")
                    val out = state.share.skipped + state.share.excluded
                    if (out > 0) append(" · ${formatCount(out)} left out")
                }
            },
            icon = Icons.Rounded.LibraryMusic,
            shape = MaterialShapes.Cookie7Sided.toShape(),
            onClick = { open(PeerSharedSongs) },
        )
        SegmentedListHeader("Community")
        NavRow(
            index = 0,
            count = 1,
            title = "Messages and rooms",
            supporting = if (state.unread > 0) "${state.unread} unread" else "Uploaders, chat rooms and your wishlist",
            icon = Icons.AutoMirrored.Rounded.Chat,
            shape = MaterialShapes.Cookie6Sided.toShape(),
            onClick = { open(PeerMessages) },
            badgeCount = state.unread,
            enabled = state.account != null,
        )
        ReplayCacheSection()
        Text(
            "Soulseek search and streaming are switched on in Music sources.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StandingCard(state: CommunityState, onShare: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val online = state.unlocked && state.phase == PresencePhase.ONLINE
    val corner by animateDpAsState(if (online) 48.dp else 20.dp, motion.spatial(), label = "standingCorner")
    Surface(
        color = if (state.unlocked) colors.surfaceContainerHigh else colors.secondaryContainer,
        contentColor = if (state.unlocked) colors.onSurface else colors.onSecondaryContainer,
        shape = RoundedCornerShape(topStart = corner, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ShapeBadge(
                    shape = presenceShape(state.phase, state.unlocked),
                    container = if (online) colors.primary else colors.surfaceContainerHighest,
                    size = 64.dp,
                ) {
                    AnimatedContent(
                        targetState = state.phase == PresencePhase.CONNECTING && state.unlocked,
                        transitionSpec = motion.crossfade(),
                        label = "standingIcon",
                    ) { connecting ->
                        when {
                            connecting -> LoadingIndicator(Modifier.size(40.dp))
                            !state.unlocked -> Icon(Icons.Rounded.Lock, contentDescription = null, tint = colors.onSurfaceVariant)
                            else -> Icon(
                                Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = if (online) colors.onPrimary else colors.onSurfaceVariant,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        state.account ?: "Not signed in",
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            state.account == null -> "Sign in to Soulseek in Music sources"
                            !state.unlocked && state.sharingOn ->
                                "${state.share.files.coerceAtMost(ShareState.MIN_SHARED_FILES)} of ${ShareState.MIN_SHARED_FILES} songs shared to unlock"
                            else -> presenceLine(state.phase, state.share, state.sharingOn)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.unlocked) colors.onSurfaceVariant else colors.onSecondaryContainer,
                    )
                }
            }
            if (!state.unlocked) {
                Button(onClick = onShare, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(
                        if (state.sharingOn) "Share music to unlock" else "Turn sharing back on",
                        modifier = Modifier.padding(start = ButtonDefaults.IconSpacing),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NavRow(
    index: Int,
    count: Int,
    title: String,
    supporting: String,
    icon: ImageVector,
    shape: Shape,
    onClick: () -> Unit,
    badgeCount: Int = 0,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(index = index, count = count, onClick = onClick, enabled = enabled, onClickLabel = "Open $title") {
        ShapeBadge(shape, colors.secondaryContainer) {
            Icon(icon, contentDescription = null, tint = colors.onSecondaryContainer)
        }
        RowTexts(title, supporting, Modifier.weight(1f))
        TrailingCount(badgeCount)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant)
    }
}
