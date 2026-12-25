package com.tanos.inami.provider.soulseek.ui.community

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.provider.soulseek.presence.PresencePhase
import com.tanos.inami.provider.ui.PeerMessages
import com.tanos.inami.provider.ui.PeerSharing

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekProfileSection(onOpen: (NavKey) -> Unit, viewModel: SoulseekCommunityViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (!state.enabled || state.account == null) return
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val open = { key: NavKey ->
        haptic.quickClick()
        onOpen(key)
    }
    val motion = InamiMotion.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, motion.fastSpatial(), label = "soulseekChevron")
    RevealColumn(modifier = Modifier.fillMaxWidth(), spacing = 3.dp) {
        SegmentedListItem(
            index = 0,
            count = if (expanded) 3 else 1,
            containerColor = if (state.sharingOn) colors.surfaceContainerHigh else colors.secondaryContainer,
            onClick = {
                haptic.quickClick()
                expanded = !expanded
            },
            onClickLabel = if (expanded) "Hide Soulseek messages and sharing" else "Show Soulseek messages and sharing",
        ) {
            ShapeBadge(
                shape = presenceShape(state.phase, locked = !state.sharingOn),
                container = if (state.phase == PresencePhase.ONLINE) colors.primary else colors.surfaceContainerHighest,
            ) {
                AnimatedContent(
                    targetState = state.phase == PresencePhase.CONNECTING,
                    transitionSpec = InamiMotion.current.crossfade(),
                    label = "presenceIcon",
                ) { connecting ->
                    when {
                        connecting -> LoadingIndicator(Modifier.size(32.dp))
                        !state.sharingOn -> Icon(Icons.Rounded.Lock, contentDescription = null)
                        else -> Icon(
                            Icons.Rounded.Hub,
                            contentDescription = null,
                            tint = if (state.phase == PresencePhase.ONLINE) colors.onPrimary else colors.onSurfaceVariant,
                        )
                    }
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    state.account.orEmpty(),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    presenceLine(state.phase, state.share, state.sharingOn),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            if (!state.sharingOn) {
                FilledTonalButton(
                    onClick = {
                        haptic.toggleSwitch()
                        viewModel.turnSharingOn()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Turn on") }
            }
            if (!expanded) TrailingCount(state.unread)
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.rotate(chevron),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ProfileLinks(state, open)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileLinks(state: CommunityState, open: (NavKey) -> Unit) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(index = 1, count = 3, onClick = { open(PeerMessages) }, onClickLabel = "Open messages") {
        ShapeBadge(MaterialShapes.Cookie6Sided.toShape(), colors.tertiaryContainer) {
            Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = null, tint = colors.onTertiaryContainer)
        }
        RowTexts(
            "Messages",
            if (state.unread > 0) "${state.unread} unread" else "Uploaders, rooms and your wishlist",
            Modifier.weight(1f),
        )
        TrailingCount(state.unread)
    }
    SegmentedListItem(index = 2, count = 3, onClick = { open(PeerSharing) }, onClickLabel = "Open sharing") {
        ShapeBadge(MaterialShapes.Square.toShape(), colors.secondaryContainer) {
            Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = colors.onSecondaryContainer)
        }
        RowTexts(
            "Sharing",
            when {
                state.activeUploads > 0 -> "${state.activeUploads} ${if (state.activeUploads == 1) "person is" else "people are"} downloading from you"
                else -> sharedSongsLine(state.share)
            },
            Modifier.weight(1f),
        )
    }
}
