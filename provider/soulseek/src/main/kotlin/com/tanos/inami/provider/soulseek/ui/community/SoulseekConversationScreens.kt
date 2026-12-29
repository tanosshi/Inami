package com.tanos.inami.provider.soulseek.ui.community

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.provider.soulseek.chat.ChatMessage
import com.tanos.inami.provider.soulseek.chat.CheckState
import com.tanos.inami.provider.soulseek.chat.MessageState

private val BubbleCorner = 20.dp
private val BubbleTail = 4.dp

@Composable
private fun bubbleShape(outgoing: Boolean, tail: Boolean): RoundedCornerShape {
    val tight = if (tail) BubbleTail else BubbleCorner
    return if (outgoing) {
        cardShape(BubbleCorner, BubbleCorner, tight, BubbleCorner)
    } else {
        cardShape(BubbleCorner, BubbleCorner, BubbleCorner, tight)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekThreadScreen(peer: String, onNavigateUp: () -> Unit, viewModel: SoulseekThreadViewModel = hiltViewModel(key = "thread:$peer")) {
    LaunchedEffect(peer) { viewModel.bind(peer) }
    LifecycleResumeEffect(peer) {
        viewModel.setVisible(true)
        onPauseOrDispose { viewModel.setVisible(false) }
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val messages = state.messages
    LaunchedEffect(messages?.size) { if (messages != null) viewModel.markRead() }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            icon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null) },
            title = { Text("Clear this conversation?") },
            text = { Text("Messages with $peer are removed from this phone. They can't be brought back.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        confirmClear = false
                        viewModel.clear()
                        onNavigateUp()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { BackButton(onNavigateUp) },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PeerAvatar(peer, size = 36.dp)
                        Column {
                            Text(peer, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                when {
                                    state.blocked -> "Blocked"
                                    state.online -> "Soulseek"
                                    else -> "You're offline"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    Box {
                        InamiTooltip("More") {
                            IconButton(onClick = { menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "More")
                            }
                        }
                        InamiDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            InamiDropdownMenuItem(
                                text = if (state.blocked) "Unblock $peer" else "Block $peer",
                                onClick = {
                                    menuOpen = false
                                    haptic.toggleSwitch()
                                    viewModel.setBlocked(!state.blocked)
                                },
                                leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                            )
                            InamiDropdownMenuItem(
                                text = "Clear conversation",
                                destructive = true,
                                onClick = {
                                    menuOpen = false
                                    confirmClear = true
                                },
                                enabled = !messages.isNullOrEmpty(),
                                leadingIcon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null) },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            Composer(
                enabled = state.online && !state.blocked,
                placeholder = when {
                    state.blocked -> "Unblock $peer to reply"
                    !state.online -> "Offline"
                    else -> "Message $peer"
                },
                onSend = viewModel::send,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            when {
                messages == null -> LoadingIndicator(Modifier.align(Alignment.Center))
                messages.isEmpty() -> InamiEmptyState(
                    message = "Say hi to $peer",
                    icon = Icons.Rounded.Forum,
                    hint = "Keep it kind. Uploaders share for free, and many ask a quick question before they do.",
                    modifier = Modifier.fillMaxSize(),
                )
                else -> MessageList(messages, onRetry = viewModel::retry, onAnswer = viewModel::answer)
            }
        }
    }
}

@Composable
private fun MessageList(messages: List<ChatMessage>, onRetry: (ChatMessage) -> Unit, onAnswer: (ChatMessage) -> Unit) {
    val listState = rememberLazyListState()
    val newestFirst = messages.asReversed()
    LaunchedEffect(messages.lastOrNull()?.id) { if (listState.firstVisibleItemIndex <= 2) listState.animateScrollToItem(0) }
    LazyColumn(
        state = listState,
        reverseLayout = true,
        modifier = Modifier.fillMaxSize().widthIn(max = CommunityContentMaxWidth),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(newestFirst, key = { _, message -> message.id }, contentType = { _, message -> if (message.checkWord != null) "check" else "bubble" }) { index, message ->
            val newer = newestFirst.getOrNull(index - 1)
            val tail = newer == null || newer.outgoing != message.outgoing
            val gap = if (tail) 10.dp else 0.dp
            Column(Modifier.fillMaxWidth().padding(top = if (newestFirst.getOrNull(index + 1)?.outgoing != message.outgoing) 8.dp else 0.dp, bottom = gap)) {
                Bubble(message, tail, onRetry)
                if (message.checkWord != null && message.checkState != null) {
                    CheckCard(message, onAnswer, Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun Bubble(message: ChatMessage, tail: Boolean, onRetry: (ChatMessage) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val failed = message.state == MessageState.FAILED
    val container by animateColorAsState(
        when {
            failed -> colors.errorContainer
            message.outgoing -> colors.primaryContainer
            else -> colors.surfaceContainerHigh
        },
        InamiMotion.current.effects(),
        label = "bubbleFill",
    )
    val content = when {
        failed -> colors.onErrorContainer
        message.outgoing -> colors.onPrimaryContainer
        else -> colors.onSurface
    }
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start,
    ) {
        Surface(
            color = container,
            contentColor = content,
            shape = bubbleShape(message.outgoing, tail),
            modifier = Modifier
                .widthIn(max = 320.dp)
                .then(
                    if (failed) {
                        Modifier.clickable(onClickLabel = "Send again") {
                            haptic.quickClick()
                            onRetry(message)
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            Text(
                message.text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        if (tail || failed || message.state == MessageState.SENDING) {
            Text(
                when (message.state) {
                    MessageState.SENDING -> "Sending"
                    MessageState.FAILED -> "Not sent · Tap to try again"
                    else -> relativeTime(message.timestamp)
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (failed) colors.error else colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, start = 6.dp, end = 6.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CheckCard(message: ChatMessage, onAnswer: (ChatMessage) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val waiting = message.checkState == CheckState.WAITING
    Surface(
        color = if (message.checkState == CheckState.FAILED) colors.errorContainer else colors.tertiaryContainer,
        contentColor = if (message.checkState == CheckState.FAILED) colors.onErrorContainer else colors.onTertiaryContainer,
        shape = cardShape(topStart = 4.dp, topEnd = 28.dp, bottomStart = 28.dp, bottomEnd = 28.dp),
        modifier = modifier.widthIn(max = 360.dp).semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        RevealColumn(Modifier.padding(16.dp), spacing = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    when (message.checkState) {
                        CheckState.PASSED -> Icons.Rounded.TaskAlt
                        CheckState.FAILED -> Icons.Rounded.ErrorOutline
                        else -> Icons.Rounded.VerifiedUser
                    },
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    when (message.checkState) {
                        CheckState.WAITING -> "Uploader check"
                        CheckState.ANSWERED -> "Answered"
                        CheckState.PASSED -> "Check passed"
                        CheckState.FAILED -> "Not accepted"
                        null -> ""
                    },
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
            Text(
                when (message.checkState) {
                    CheckState.WAITING -> "They want to know you're a person before sharing. Reply with the word they asked for."
                    CheckState.ANSWERED -> "Sent \"${message.checkWord}\". Waiting for them to let you in."
                    CheckState.PASSED -> "You're through. Try the download again."
                    CheckState.FAILED -> "They said that wasn't right. Read their message and reply yourself."
                    null -> ""
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            AnimatedVisibility(
                visible = waiting,
                enter = fadeIn(InamiMotion.current.effects()) + scaleIn(InamiMotion.current.fastSpatial()) +
                    expandVertically(InamiMotion.current.fastSpatial(), clip = false),
                exit = fadeOut(InamiMotion.current.fastEffects()) + scaleOut(InamiMotion.current.fastSpatial()) +
                    shrinkVertically(InamiMotion.current.fastSpatial(), clip = false),
            ) {
                Button(
                    onClick = {
                        haptic.quickClick()
                        onAnswer(message)
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Reply \"${message.checkWord}\"") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Composer(enabled: Boolean, placeholder: String, onSend: (String) -> Unit, avatarName: String? = null, draftKey: String = "") {
    var draft by rememberSaveable(draftKey) { mutableStateOf("") }
    val haptic = LocalHapticController.current
    val canSend = enabled && draft.isNotBlank()
    val send = {
        if (canSend) {
            haptic.quickClick()
            onSend(draft)
            draft = ""
        }
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (avatarName != null) PeerAvatar(avatarName, size = 40.dp, modifier = Modifier.padding(bottom = 8.dp))
            TextField(
                value = draft,
                onValueChange = { draft = it.take(MAX_DRAFT) },
                enabled = enabled,
                placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                maxLines = 5,
                shape = cardShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.weight(1f),
            )
            InamiTooltip("Send") {
                FilledIconButton(
                    onClick = send,
                    enabled = canSend,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(56.dp),
                ) { Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send") }
            }
        }
    }
}

private const val MAX_DRAFT = 2_000
