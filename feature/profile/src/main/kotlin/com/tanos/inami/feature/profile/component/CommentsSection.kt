package com.tanos.inami.feature.profile.component

import androidx.compose.material3.Button
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.profile.viewmodel.CommentsUiState
import com.tanos.inami.model.TrackComment

@Composable
fun CommentsSection(
    state: CommentsUiState,
    onAddComment: (String) -> Unit,
    onDeleteComment: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val seekTo = { positionMs: Long ->
        haptic.microDialPrecision()
        onSeekTo(positionMs)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Comments",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            InamiTooltip("Add comment at current position") {
                FilledTonalIconButton(
                    onClick = {
                        haptic.quickClick()
                        showAddDialog = true
                    },
                    enabled = state.trackId != null,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add comment at current position")
                }
            }
        }

        CommentMarkerBar(
            comments = state.comments,
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            onMarkerClick = seekTo,
        )

        if (state.comments.isEmpty()) {
            Text(
                text = "No comments yet. Tap + to drop one at the current spot.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.comments, key = { it.id }) { comment ->
                    CommentRow(
                        comment = comment,
                        onClick = { seekTo(comment.positionMs) },
                        onDelete = {
                            haptic.quickClick()
                            onDeleteComment(comment.id)
                        },
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddCommentDialog(
            positionMs = state.positionMs,
            onConfirm = {
                haptic.successPulse()
                onAddComment(it)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false },
        )
    }
}

@Composable
private fun CommentMarkerBar(
    comments: List<TrackComment>,
    positionMs: Long,
    durationMs: Long,
    onMarkerClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var barWidthPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val safeDuration = durationMs.coerceAtLeast(1L)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
            .onSizeChanged { barWidthPx = it.width },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(cardShapes.extraSmall)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        val playedFraction = (positionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
        Box(
            modifier = Modifier
                .fillMaxWidth(playedFraction)
                .height(4.dp)
                .clip(cardShapes.extraSmall)
                .background(MaterialTheme.colorScheme.primary),
        )
        comments.forEach { comment ->
            val fraction = (comment.positionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
            val xDp = with(density) { (barWidthPx * fraction).toDp() }
            Box(
                modifier = Modifier
                    .offset(x = xDp - MARKER_SIZE / 2)
                    .size(MARKER_SIZE)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiary),
            ) {
                IconButton(
                    onClick = { onMarkerClick(comment.positionMs) },
                    modifier = Modifier.size(MARKER_SIZE),
                    shapes = IconButtonDefaults.shapes(),
                ) {}
            }
        }
    }
}

@Composable
private fun CommentRow(
    comment: TrackComment,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = comment.author,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp), shapes = ButtonDefaults.shapes()) {
                    Text(
                        text = formatTimestamp(comment.positionMs),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            var expanded by remember(comment.body) { mutableStateOf(false) }
            val lineCount = remember(comment.body) { comment.body.count { it == '\n' } + 1 }
            val isLong = lineCount > 5

            Text(
                text = comment.body,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (isLong && !expanded) 5 else Int.MAX_VALUE,
                overflow = if (isLong && !expanded) TextOverflow.Ellipsis else TextOverflow.Clip,
            )

            if (isLong) {
                Text(
                    text = if (expanded) "Show less" else "Show more",
                    style = MaterialTheme.typography.labelLargeEmphasized.copy(
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clickable { expanded = !expanded }
                )
            }
        }
        InamiTooltip("Delete comment") {
            IconButton(onClick = onDelete, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Delete comment",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AddCommentDialog(
    positionMs: Long,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Comment at ${formatTimestamp(positionMs)}", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Your comment") },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                enabled = text.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
            ) { Text("Post") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

internal fun formatTimestamp(positionMs: Long): String {
    val totalSec = (positionMs / 1000).coerceAtLeast(0)
    val minutes = totalSec / 60
    val seconds = totalSec % 60
    return "%d:%02d".format(minutes, seconds)
}

private val MARKER_SIZE = 12.dp
