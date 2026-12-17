package com.tanos.inami.provider.soulseek.ui.community

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.provider.soulseek.chat.JoinedRoomState
import com.tanos.inami.provider.soulseek.chat.RoomLine
import kotlinx.coroutines.launch

private const val RUN_GAP_MS = 3 * 60_000L

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekRoomScreen(
    room: String,
    onNavigateUp: () -> Unit,
    onOpenThread: (String) -> Unit,
    viewModel: SoulseekRoomViewModel = hiltViewModel(key = "room:$room"),
) {
    LaunchedEffect(room) { viewModel.bind(room) }
    LifecycleResumeEffect(room) {
        viewModel.setVisible(true)
        onPauseOrDispose { viewModel.setVisible(false) }
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val joined = state.room
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { BackButton(onNavigateUp) },
                title = {
                    Column {
                        Text(room, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when {
                                joined == null -> "Not joined"
                                joined.joining -> "Joining"
                                !state.online -> "Offline"
                                else -> "${formatCount(joined.members)} here · live"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (joined != null) {
                        InamiTooltip("Leave room") {
                            IconButton(
                                onClick = {
                                    haptic.quickClick()
                                    viewModel.leave()
                                    onNavigateUp()
                                },
                                shapes = IconButtonDefaults.shapes(),
                            ) { Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "Leave room") }
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (joined != null) {
                Composer(
                    enabled = state.online && !joined.joining,
                    placeholder = if (state.online) "Add to the conversation" else "Offline",
                    onSend = viewModel::say,
                    avatarName = state.account,
                    draftKey = room,
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            when {
                joined == null -> InamiEmptyState(
                    message = "You're not in $room",
                    icon = Icons.Rounded.Groups,
                    hint = "Rooms are live: you see what's said while you're in them.",
                    actionLabel = if (state.online) "Join" else null,
                    onAction = {
                        haptic.quickClick()
                        viewModel.join()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                joined.joining && joined.lines.isEmpty() -> LoadingIndicator(Modifier.align(Alignment.Center))
                else -> RoomFeed(
                    room = joined,
                    account = state.account,
                    onMessage = onOpenThread,
                    onBlock = viewModel::block,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RoomFeed(
    room: JoinedRoomState,
    account: String?,
    onMessage: (String) -> Unit,
    onBlock: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val motion = InamiMotion.current
    val newestFirst = room.lines.asReversed()
    val atBottom by remember { derivedStateOf { listState.firstVisibleItemIndex <= 1 } }
    var unseen by remember { mutableIntStateOf(0) }
    val newestId = room.lines.lastOrNull()?.id
    LaunchedEffect(newestId) {
        if (newestId == null) return@LaunchedEffect
        if (atBottom || room.lines.last().own) listState.animateScrollToItem(0) else unseen++
    }
    LaunchedEffect(atBottom) { if (atBottom) unseen = 0 }
    Box(Modifier.fillMaxSize().widthIn(max = CommunityContentMaxWidth)) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
        ) {
            if (newestFirst.isEmpty()) {
                item(key = "prompt", contentType = "prompt") { QuietPrompt() }
            }
            itemsIndexed(newestFirst, key = { _, line -> line.id }, contentType = { _, _ -> "comment" }) { index, line ->
                val older = newestFirst.getOrNull(index + 1)
                val startsRun = older == null || older.username != line.username || line.at - older.at > RUN_GAP_MS
                RoomComment(
                    line = line,
                    startsRun = startsRun,
                    mentionsMe = !line.own && account != null && line.text.contains(account, ignoreCase = true),
                    onMessage = onMessage,
                    onBlock = onBlock,
                    modifier = Modifier.animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = null),
                )
            }
            item(key = "header", contentType = "header") { RoomHeader(room) }
        }
        AnimatedVisibility(
            visible = unseen > 0 && !atBottom,
            enter = fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial()),
            exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial()),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
        ) {
            FilledTonalButton(
                onClick = { scope.launch { jumpToNewest(listState) } },
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(
                    if (unseen == 1) "1 new line" else "$unseen new lines",
                    modifier = Modifier.padding(start = ButtonDefaults.IconSpacing),
                )
            }
        }
    }
}

private suspend fun jumpToNewest(listState: LazyListState) = listState.animateScrollToItem(0)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RoomHeader(room: JoinedRoomState) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainer,
        shape = RoundedCornerShape(topStart = 48.dp, topEnd = 28.dp, bottomStart = 28.dp, bottomEnd = 28.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ShapeBadge(MaterialShapes.Clover8Leaf.toShape(), colors.secondaryContainer, size = 64.dp) {
                    Icon(Icons.Rounded.Groups, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(32.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(room.name, style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${formatCount(room.members)} people here",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (room.people.isNotEmpty()) PeopleStack(room.people, room.members)
            Text(
                "Lines said while you're away aren't kept. Be kind: most people here share for free.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PeopleStack(people: List<String>, members: Int) {
    val shown = people.take(6)
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "Including ${shown.joinToString()}" },
    ) {
        shown.forEachIndexed { index, name ->
            Box(
                Modifier
                    .offset(x = (-8 * index).dp)
                    .background(colors.surfaceContainer, CircleShape)
                    .padding(2.dp),
            ) { PeerAvatar(name, size = 32.dp) }
        }
        val more = members - shown.size
        if (more > 0) {
            Text(
                "+${formatCount(more)}",
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = colors.onSurfaceVariant,
                modifier = Modifier.offset(x = (-8 * shown.size + 12).dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuietPrompt() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Quiet for now", style = MaterialTheme.typography.titleMediumEmphasized)
        Text(
            "New lines appear here as people talk.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RoomComment(
    line: RoomLine,
    startsRun: Boolean,
    mentionsMe: Boolean,
    onMessage: (String) -> Unit,
    onBlock: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    var menuOpen by rememberSaveable(line.id) { mutableStateOf(false) }
    val fill by animateColorAsState(
        when {
            menuOpen -> colors.surfaceContainerHigh
            mentionsMe -> colors.tertiaryContainer
            else -> colors.surface
        },
        InamiMotion.current.effects(),
        label = "commentFill",
    )
    Box(modifier.padding(top = if (startsRun) 10.dp else 0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(fill, RoundedCornerShape(20.dp))
                .combinedClickable(
                    enabled = !line.own,
                    onClickLabel = "Actions for ${line.username}",
                    onLongClick = {
                        haptic.quickClick()
                        menuOpen = true
                    },
                    onClick = { menuOpen = true },
                )
                .padding(horizontal = 8.dp, vertical = if (startsRun) 8.dp else 2.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (startsRun) PeerAvatar(line.username, size = 36.dp) else Spacer(Modifier.width(36.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (startsRun) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (line.own) "${line.username} (you)" else line.username,
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = if (line.own) colors.primary else colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text("· ${relativeTime(line.at)}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        if (mentionsMe) {
                            Text("mentions you", style = MaterialTheme.typography.labelSmallEmphasized, color = colors.onTertiaryContainer)
                        }
                    }
                }
                Text(
                    line.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (mentionsMe) colors.onTertiaryContainer else colors.onSurface,
                )
            }
        }
        InamiDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            InamiDropdownMenuItem(
                text = "Message ${line.username}",
                onClick = {
                    menuOpen = false
                    onMessage(line.username)
                },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = null) },
            )
            InamiDropdownMenuItem(
                text = "Block ${line.username}",
                onClick = {
                    menuOpen = false
                    haptic.toggleSwitch()
                    onBlock(line.username)
                },
                leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
            )
        }
    }
}
