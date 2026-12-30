package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.CrossSyncRetry
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.HeroButton
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.InamiSwitchRow
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem

private enum class RetryCopy { ANOTHER, SAME }

private const val SHOWN_FAILURES = 5

/**
 * Says what went wrong with each song, then asks how it is tried again: the same upload, or another upload of it,
 * keeping the playlist's details or taking the new copy's own.
 */
@Composable
internal fun PendingRetrySheet(
    items: List<PendingPlaylistTrackItem>,
    onRetry: (CrossSyncRetry) -> Unit,
    onDismiss: () -> Unit,
) {
    val gone = remember(items) { items.count(PendingPlaylistTrackItem::sourceLooksGone) }
    var copy by rememberSaveable { mutableStateOf(if (gone > 0) RetryCopy.ANOTHER else RetryCopy.SAME) }
    var keepDetails by rememberSaveable { mutableStateOf(true) }
    InamiSheet(
        title = if (items.size == 1) "This song didn't download" else "${items.size} songs didn't download",
        onDismiss = onDismiss,
    ) {
        FailedSongs(items)
        RevealColumn(spacing = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                SegmentedListHeader("How to retry")
                RetryCopy.entries.forEachIndexed { index, option ->
                    RetryChoice(index, option, chosen = option == copy, detail = option.detail(gone, items.size)) { copy = option }
                }
            }
            AnimatedVisibility(visible = copy == RetryCopy.ANOTHER) {
                InamiSwitchRow(
                    index = 0,
                    count = 1,
                    title = "Keep title and cover",
                    detail = if (keepDetails) "From this playlist" else "The new copy brings its own",
                    icon = Icons.Rounded.Sell,
                    checked = keepDetails,
                    onCheckedChange = { keepDetails = it },
                )
            }
        }
        HeroButton(
            label = if (items.size == 1) "Retry" else "Retry ${items.size} songs",
            primary = true,
            modifier = Modifier.fillMaxWidth(),
        ) { onRetry(if (copy == RetryCopy.SAME) CrossSyncRetry.SameCopy else CrossSyncRetry.AnotherCopy(keepDetails)) }
    }
}

private fun RetryCopy.detail(gone: Int, total: Int): String = when (this) {
    RetryCopy.ANOTHER -> when {
        gone == 0 -> "Another upload of about the same length"
        total == 1 -> "Best here: the upload is gone"
        gone == 1 -> "Best here: 1 upload is gone"
        else -> "Best here: $gone uploads are gone"
    }
    RetryCopy.SAME -> "Best after a lost connection"
}

@Composable
private fun FailedSongs(items: List<PendingPlaylistTrackItem>) {
    val shown = items.take(SHOWN_FAILURES)
    val hidden = items.size - shown.size
    val count = shown.size + if (hidden > 0) 1 else 0
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        shown.forEachIndexed { index, item ->
            SegmentedListItem(index = index, count = count, containerColor = container) {
                val track = item.pending.remoteTrack
                ArtworkImage(model = track.thumbnailUrl, contentDescription = null, modifier = Modifier.size(48.dp))
                InamiRowText(title = track.title, detail = item.failureReason, detailColor = MaterialTheme.colorScheme.error)
            }
        }
        if (hidden > 0) {
            SegmentedListItem(index = shown.size, count = count, containerColor = container) {
                Text("and $hidden more", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RetryChoice(index: Int, option: RetryCopy, chosen: Boolean, detail: String, onPick: () -> Unit) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val ink = if (chosen) colors.onSecondaryContainer else colors.onSurface
    SegmentedListItem(
        index = index,
        count = RetryCopy.entries.size,
        modifier = Modifier.semantics {
            role = Role.RadioButton
            selected = chosen
        },
        onClick = {
            haptic.quickClick()
            onPick()
        },
        containerColor = if (chosen) colors.secondaryContainer else colors.surfaceContainerHigh,
    ) {
        Icon(if (option == RetryCopy.SAME) Icons.Rounded.Replay else Icons.Rounded.CloudSync, contentDescription = null, tint = ink)
        InamiRowText(
            title = if (option == RetryCopy.SAME) "Same upload again" else "Find another copy",
            detail = detail,
            color = ink,
            detailColor = if (chosen) colors.onSecondaryContainer else colors.onSurfaceVariant,
        )
        if (chosen) Icon(Icons.Rounded.Check, contentDescription = null, tint = ink)
    }
}
