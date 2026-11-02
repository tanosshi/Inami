package com.tanos.inami.feature.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.shell.uipresets.YtmCommentsViewModel
import com.tanos.inami.designsystem.LocalHapticController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DefaultCommentsOverlay(
    onBack: () -> Unit,
    allowNetworkFetch: Boolean = true,
    showProfilePictures: Boolean = true,
    commentsViewModel: YtmCommentsViewModel = hiltViewModel(),
    playerViewModel: PlayerBarViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    BackHandler(onBack = onBack)
    val commentsState by commentsViewModel.state.collectAsStateWithLifecycle()
    val playbackState by playerViewModel.state.collectAsStateWithLifecycle()
    val song = playbackState.currentSong
    val isAmoled = MaterialTheme.colorScheme.surface == Color.Black &&
        MaterialTheme.colorScheme.surfaceContainerLow == Color.Black

    LaunchedEffect(song?.id, allowNetworkFetch) {
        if (allowNetworkFetch) {
            commentsViewModel.load(song?.id, song?.artist, song?.title, song?.streamSourceUrl)
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth().heightIn(min = 520.dp),
        color = MaterialTheme.colorScheme.background,
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Comments", fontWeight = FontWeight.SemiBold)
                            Text(
                                text = song?.let { "${it.title} • ${commentsState.comments.size} comments" }
                                    ?: "Nothing is playing",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { haptic.quickClick(); onBack() }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close comments")
                        }
                    },
                    actions = {
                        Box(
                            modifier = Modifier
                                .padding(end = 20.dp)
                                .size(width = 36.dp, height = 4.dp)
                                .background(
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                    RoundedCornerShape(2.dp),
                                ),
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            },
        ) { padding ->
            when {
                commentsState.loading -> LoadingComments(Modifier.fillMaxSize().padding(padding))
                commentsState.error != null -> CommentMessage(
                    title = "Comments unavailable",
                    message = commentsState.error ?: "Couldn't load comments.",
                    modifier = Modifier.fillMaxSize().padding(padding),
                )
                commentsState.comments.isEmpty() -> CommentMessage(
                    title = if (allowNetworkFetch) "No comments yet" else "Offline mode is active",
                    message = if (allowNetworkFetch) {
                        "There aren't any public comments for this song."
                    } else {
                        "Comments can be loaded again after offline mode is disabled."
                    },
                    modifier = Modifier.fillMaxSize().padding(padding),
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(
                        horizontal = if (isAmoled) 12.dp else 16.dp,
                        vertical = if (isAmoled) 6.dp else 12.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (isAmoled) 6.dp else 12.dp),
                ) {
                    items(
                        items = commentsState.comments,
                        key = { "${it.user}|${it.date}|${it.text}" },
                    ) { comment ->
                        MaterialCommentCard(
                            comment = comment,
                            compact = isAmoled,
                            showProfilePicture = showProfilePictures,
                            onTimestampClick = playerViewModel::seekTo,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingComments(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        LoadingIndicator()
    }
}

@Composable
private fun CommentMessage(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.Forum,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun MaterialCommentCard(
    comment: EnrichedComment,
    compact: Boolean,
    showProfilePicture: Boolean,
    onTimestampClick: (Long) -> Unit,
) {
    val haptic = LocalHapticController.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 10.dp else 16.dp,
                vertical = if (compact) 8.dp else 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (showProfilePicture && comment.profile.isNotBlank()) {
                ArtworkImage(
                    model = comment.profile,
                    contentDescription = null,
                    modifier = Modifier.size(if (compact) 40.dp else 44.dp),
                    shape = CircleShape,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(if (compact) 40.dp else 44.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = comment.user.take(1).uppercase(),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = comment.user,
                    style = if (compact) {
                        MaterialTheme.typography.labelLarge
                    } else {
                        MaterialTheme.typography.titleSmall
                    },
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (comment.date.isNotBlank() || comment.provider.isNotBlank()) {
                    Text(
                        text = buildString {
                            if (comment.provider.isNotBlank()) append(comment.provider)
                            if (comment.provider.isNotBlank() && comment.date.isNotBlank()) append(" • ")
                            if (comment.date.isNotBlank()) append(com.tanos.inami.common.CommentDates.display(comment.date))
                        },
                        style = if (compact) {
                            MaterialTheme.typography.labelSmall
                        } else {
                            MaterialTheme.typography.labelMedium
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                
                var expanded by remember(comment.text) { mutableStateOf(false) }
                val lineCount = remember(comment.text) { comment.text.count { it == '\n' } + 1 }
                val isLong = lineCount > 5 || comment.text.length > 300
                
                RichCommentText(
                    text = comment.text,
                    style = if (compact) {
                        MaterialTheme.typography.bodyMedium
                    } else {
                        MaterialTheme.typography.bodyLarge
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    onTimestampClick = onTimestampClick,
                    modifier = Modifier.padding(top = if (compact) 4.dp else 8.dp),
                    maxLines = if (isLong && !expanded) 5 else Int.MAX_VALUE
                )
                
                if (isLong) {
                    Text(
                        text = if (expanded) "collapse" else "show more",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clickable { haptic.quickClick(); expanded = !expanded }
                    )
                }
            }
        }
    }
}
