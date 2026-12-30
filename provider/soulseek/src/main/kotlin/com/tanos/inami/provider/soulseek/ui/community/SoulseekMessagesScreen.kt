package com.tanos.inami.provider.soulseek.ui.community

import androidx.compose.material3.Button
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.data.FeatureDestination
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiErrorState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.provider.soulseek.chat.ChatThread
import com.tanos.inami.provider.soulseek.chat.RoomsState
import com.tanos.inami.provider.soulseek.presence.PresencePhase
import com.tanos.inami.provider.soulseek.presence.WishlistEntry
import com.tanos.inami.provider.soulseek.share.SoulseekShareConfig
import com.tanos.inami.provider.ui.PeerRoom
import com.tanos.inami.provider.ui.PeerSharing
import com.tanos.inami.provider.ui.PeerThread

private enum class MessagesTab(val label: String) { DIRECT("Direct"), ROOMS("Rooms"), WISHLIST("Wishlist") }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekMessagesScreen(
    onNavigateUp: () -> Unit,
    onOpen: (NavKey) -> Unit,
    viewModel: SoulseekMessagesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val health = LocalFeatureHealth.current
    val motion = InamiMotion.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var tab by rememberSaveable { mutableStateOf(MessagesTab.DIRECT) }
    var composing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(tab) { if (tab == MessagesTab.ROOMS && state.rooms.available.isEmpty()) viewModel.refreshRooms() }

    if (composing) {
        NewMessageDialog(
            onDismiss = { composing = false },
            onOpen = { peer ->
                composing = false
                onOpen(PeerThread(peer))
            },
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Messages", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = {
                    Text(
                        state.account?.let { "Soulseek · $it" } ?: "Soulseek",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = { BackButton(onNavigateUp) },
                actions = {
                    if (tab == MessagesTab.ROOMS) {
                        InamiTooltip("Refresh rooms") {
                            IconButton(
                                onClick = {
                                    haptic.quickClick()
                                    viewModel.refreshRooms()
                                },
                                enabled = state.phase == PresencePhase.ONLINE && !state.rooms.listLoading,
                                shapes = IconButtonDefaults.shapes(),
                            ) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh rooms") }
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = tab == MessagesTab.DIRECT && state.phase == PresencePhase.ONLINE,
                enter = fadeIn(motion.effects()) + androidx.compose.animation.scaleIn(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + androidx.compose.animation.scaleOut(motion.fastSpatial()),
            ) {
                ExtendedFloatingActionButton(
                    onClick = {
                        haptic.quickClick()
                        composing = true
                    },
                    icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    text = { Text("New message") },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.fillMaxSize().widthIn(max = CommunityContentMaxWidth)) {
                InamiConnectedChoiceGroup(
                    options = MessagesTab.entries,
                    selected = tab,
                    onSelect = { tab = it },
                    label = { it.label },
                    icon = {
                        when (it) {
                            MessagesTab.DIRECT -> Icons.AutoMirrored.Rounded.Chat
                            MessagesTab.ROOMS -> Icons.Rounded.Groups
                            MessagesTab.WISHLIST -> Icons.Rounded.Bookmark
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
                OfflineBanner(state.phase, onOpenSharing = { onOpen(PeerSharing) }, onSignIn = { health.open(FeatureDestination.SOULSEEK) })
                AnimatedContent(tab, transitionSpec = motion.crossfade(), label = "messagesTab") { current ->
                    when (current) {
                        MessagesTab.DIRECT -> DirectTab(state.threads, onOpen)
                        MessagesTab.ROOMS -> RoomsTab(state.rooms, state.phase == PresencePhase.ONLINE, onOpen, viewModel::join)
                        MessagesTab.WISHLIST -> WishlistTab(
                            entries = state.wishlist,
                            onAdd = viewModel::addWish,
                            onRemove = viewModel::removeWish,
                            onSeen = viewModel::seenWish,
                            onDownload = viewModel::download,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OfflineBanner(current: PresencePhase, onOpenSharing: () -> Unit, onSignIn: () -> Unit) {
    val phase = rememberLastShown(current.takeIf { it != PresencePhase.ONLINE }) ?: current
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = current != PresencePhase.ONLINE,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = cardShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 4.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (phase) {
                    PresencePhase.CONNECTING -> LoadingIndicator(Modifier.size(32.dp))
                    PresencePhase.LOCKED -> Icon(Icons.Rounded.Lock, contentDescription = null)
                    else -> Icon(Icons.Rounded.CloudOff, contentDescription = null)
                }
                Text(
                    when (phase) {
                        PresencePhase.CONNECTING -> "Connecting to Soulseek"
                        PresencePhase.LOCKED -> "Locked while sharing is off"
                        PresencePhase.SIGNED_OUT -> "Signed out of Soulseek"
                        PresencePhase.ELSEWHERE -> "Signed in on another device"
                        else -> "Offline. Messages arrive once you're back online"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                val action: Pair<String, () -> Unit>? = when (phase) {
                    PresencePhase.LOCKED -> "Sharing" to onOpenSharing
                    PresencePhase.ELSEWHERE -> "Open" to onOpenSharing
                    PresencePhase.SIGNED_OUT -> "Sign in" to onSignIn
                    PresencePhase.OFFLINE, PresencePhase.CONNECTING, PresencePhase.ONLINE -> null
                }
                if (action != null) {
                    FilledTonalButton(
                        onClick = {
                            haptic.quickClick()
                            action.second()
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(action.first) }
                }
            }
        }
    }
}

@Composable
private fun DirectTab(threads: List<ChatThread>?, onOpen: (NavKey) -> Unit) {
    when {
        threads == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        threads.isEmpty() -> InamiEmptyState(
            message = "No messages yet",
            icon = Icons.Rounded.Forum,
            hint = "Uploaders sometimes write before they share a file. Their messages land here, and Inami flags checks " +
                "you need to answer.",
            modifier = Modifier.fillMaxSize(),
        )
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            itemsIndexed(threads, key = { _, thread -> thread.peer }, contentType = { _, _ -> "thread" }) { index, thread ->
                ThreadRow(thread, index, threads.size, onClick = { onOpen(PeerThread(thread.peer)) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.ThreadRow(thread: ChatThread, index: Int, count: Int, onClick: () -> Unit) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val unread = thread.unread > 0
    SegmentedListItem(
        index = index,
        count = count,
        onClick = {
            haptic.quickClick()
            onClick()
        },
        onClickLabel = "Open conversation",
        containerColor = if (thread.pendingCheck != null) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.effects()),
    ) {
        PeerAvatar(thread.peer)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    thread.peer,
                    style = if (unread) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    relativeTime(thread.lastAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                when {
                    thread.pendingCheck != null -> "Asks you to reply \"${thread.pendingCheck}\""
                    thread.outgoingPreview -> "You: ${thread.preview}"
                    else -> thread.preview
                },
                style = if (unread) MaterialTheme.typography.bodyMediumEmphasized else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (thread.pendingCheck != null) {
            Icon(Icons.Rounded.VerifiedUser, contentDescription = "Check waiting", tint = MaterialTheme.colorScheme.onTertiaryContainer)
        } else {
            TrailingCount(thread.unread)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RoomsTab(rooms: RoomsState, online: Boolean, onOpen: (NavKey) -> Unit, onJoin: (String) -> Unit) {
    val haptic = LocalHapticController.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
    ) {
        val joined = rooms.joined.values.sortedBy { it.name.lowercase() }
        if (joined.isNotEmpty()) {
            item(key = "joinedHeader", contentType = "header") { SegmentedListHeader("Joined") }
            itemsIndexed(joined, key = { _, room -> "joined:${room.name}" }, contentType = { _, _ -> "room" }) { index, room ->
                SegmentedListItem(
                    index = index,
                    count = joined.size,
                    onClick = {
                        haptic.quickClick()
                        onOpen(PeerRoom(room.name))
                    },
                    onClickLabel = "Open room",
                ) {
                    ShapeBadge(MaterialShapes.Clover8Leaf.toShape(), MaterialTheme.colorScheme.secondaryContainer) {
                        Icon(Icons.Rounded.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    RowTexts(
                        room.name,
                        if (room.joining) "Joining" else "${formatCount(room.members)} people here",
                        Modifier.weight(1f),
                    )
                    TrailingCount(room.unread)
                }
            }
        }
        item(key = "browseHeader", contentType = "header") { SegmentedListHeader("Popular rooms") }
        when {
            rooms.listLoading && rooms.available.isEmpty() -> item(key = "loading", contentType = "state") {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
            }
            rooms.error != null && rooms.available.isEmpty() -> item(key = "error", contentType = "state") {
                InamiErrorState(message = rooms.error, compact = true)
            }
            rooms.available.isEmpty() -> item(key = "empty", contentType = "state") {
                InamiEmptyState(
                    message = if (online) "No rooms listed" else "Rooms show up once you're online",
                    icon = Icons.Rounded.Groups,
                    compact = true,
                )
            }
            else -> {
                val available = rooms.available.filter { it.name !in rooms.joined }.take(MAX_LISTED_ROOMS)
                itemsIndexed(available, key = { _, room -> "room:${room.name}" }, contentType = { _, _ -> "room" }) { index, room ->
                    SegmentedListItem(
                        index = index,
                        count = available.size,
                        onClick = {
                            haptic.quickClick()
                            onJoin(room.name)
                            onOpen(PeerRoom(room.name))
                        },
                        enabled = online,
                        onClickLabel = "Join room",
                    ) {
                        RowTexts(room.name, "${formatCount(room.users)} people", Modifier.weight(1f))
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

private const val MAX_LISTED_ROOMS = 80

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WishlistTab(
    entries: List<WishlistEntry>,
    onAdd: (String) -> Boolean,
    onRemove: (String) -> Unit,
    onSeen: (String) -> Unit,
    onDownload: (SoulseekSearchItem) -> Unit,
) {
    val haptic = LocalHapticController.current
    var draft by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val full = entries.size >= SoulseekShareConfig.MAX_WISHES
    val add = {
        if (onAdd(draft)) {
            haptic.successPulse()
            draft = ""
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
    ) {
        item(key = "add", contentType = "field") {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(MAX_WISH_LENGTH) },
                label = { Text(if (full) "Wishlist full (${SoulseekShareConfig.MAX_WISHES})" else "Search to keep running") },
                supportingText = { Text("The server repeats it every few minutes and Inami keeps what turns up") },
                enabled = !full,
                singleLine = true,
                shape = cardShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                trailingIcon = {
                    IconButton(
                        onClick = add,
                        enabled = draft.trim().length >= SoulseekShareConfig.MIN_WISH_LENGTH && !full,
                        shapes = IconButtonDefaults.shapes(),
                    ) { Icon(Icons.Rounded.Add, contentDescription = "Add to wishlist") }
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
        }
        if (entries.isEmpty()) {
            item(key = "empty", contentType = "state") {
                InamiEmptyState(
                    message = "Nothing on your wishlist",
                    icon = Icons.Rounded.Bookmark,
                    hint = "Add a rare album or artist. New copies that appear on the network show up here.",
                    compact = true,
                )
            }
        }
        entries.forEachIndexed { index, entry ->
            item(key = "wish:${entry.query}", contentType = "wish") {
                val open = expanded == entry.query
                SegmentedListItem(
                    index = index,
                    count = entries.size,
                    onClick = {
                        haptic.quickClick()
                        expanded = if (open) null else entry.query
                        onSeen(entry.query)
                    },
                    containerColor = if (open) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.animateItem(
                        fadeInSpec = InamiMotion.current.effects(),
                        placementSpec = InamiMotion.current.spatial(),
                        fadeOutSpec = InamiMotion.current.effects(),
                    ),
                ) {
                    RevealColumn(Modifier.weight(1f), spacing = 8.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            RowTexts(
                                entry.query,
                                when {
                                    entry.lastRunAt == 0L -> "Waiting for its turn"
                                    entry.items.isEmpty() -> "Nothing yet · checked ${relativeTime(entry.lastRunAt)} ago"
                                    else -> "${entry.items.size} found · checked ${relativeTime(entry.lastRunAt)} ago"
                                },
                                Modifier.weight(1f),
                            )
                            TrailingCount(entry.newCount)
                            InamiTooltip("Remove ${entry.query}") {
                                IconButton(
                                    onClick = {
                                        haptic.quickClick()
                                        onRemove(entry.query)
                                    },
                                    shapes = IconButtonDefaults.shapes(),
                                ) { Icon(Icons.Rounded.Close, contentDescription = "Remove ${entry.query}") }
                            }
                        }
                        AnimatedVisibility(
                            visible = open && entry.items.isNotEmpty(),
                            enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
                            exit = fadeOut(InamiMotion.current.fastEffects()) + shrinkVertically(InamiMotion.current.spatial()),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                entry.items.take(MAX_WISH_RESULTS).forEach { item -> WishResult(item, onDownload) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WishResult(item: SoulseekSearchItem, onDownload: (SoulseekSearchItem) -> Unit) {
    val haptic = LocalHapticController.current
    var sent by remember(item) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(
                item.fileName.substringAfterLast('\\').substringAfterLast('/'),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Text(
                buildString {
                    append(item.username)
                    append(" · ")
                    append(formatBytes(item.sizeBytes))
                    item.bitrateKbps?.let { append(" · $it kbps") }
                    if (!item.freeUploadSlot) append(" · queued")
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip(if (sent) "Download started" else "Download") {
            IconButton(
                onClick = {
                    haptic.quickClick()
                    sent = true
                    onDownload(item)
                },
                enabled = !sent,
                shapes = IconButtonDefaults.shapes(),
            ) { Icon(Icons.Rounded.Download, contentDescription = "Download") }
        }
    }
}

private const val MAX_WISH_LENGTH = 80
private const val MAX_WISH_RESULTS = 12

@Composable
private fun NewMessageDialog(onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val valid = name.trim().isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = null) },
        title = { Text("New message", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_USERNAME) },
                label = { Text("Soulseek username") },
                singleLine = true,
                shape = cardShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (valid) onOpen(name.trim()) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = {
            Button(onClick = { onOpen(name.trim()) }, enabled = valid, shapes = ButtonDefaults.shapes()) { Text("Open") }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

private const val MAX_USERNAME = 30
