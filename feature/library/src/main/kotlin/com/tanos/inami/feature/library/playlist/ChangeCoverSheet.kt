package com.tanos.inami.feature.library.playlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiRowIcon
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.theme.badgeShape

@Composable
internal fun ChangeCoverSheet(
    detail: PlaylistDetailState,
    onSetCover: (String?) -> Unit,
    onPickImage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val current = detail.playlist?.customArtworkUri
    val covers = remember(detail.tracks, detail.onlineTracks) {
        (detail.tracks.asSequence().mapNotNull { it.artworkUri } + detail.onlineTracks.asSequence().mapNotNull { it.thumbnailUrl })
            .distinct().take(MaxCovers).toList()
    }
    fun choose(cover: String?) {
        haptic.successPulse()
        onSetCover(cover)
        onDismiss()
    }
    InamiSheet(title = "Change cover", subtitle = detail.playlist?.name, onDismiss = onDismiss) {
        if (covers.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                covers.chunked(CoversPerRow).forEachIndexed { row, line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        line.forEachIndexed { column, cover ->
                            CoverChoice(
                                cover = cover,
                                number = row * CoversPerRow + column + 1,
                                selected = cover == current,
                                onClick = { choose(cover) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(CoversPerRow - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        val count = if (current == null) 1 else 2
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            SegmentedListItem(
                index = 0,
                count = count,
                onClick = {
                    haptic.quickClick()
                    onPickImage()
                },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                InamiRowIcon(Icons.Rounded.Image)
                InamiRowText("Choose a picture", "From this phone")
            }
            if (current != null) {
                SegmentedListItem(
                    index = 1,
                    count = count,
                    onClick = { choose(null) },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    InamiRowIcon(Icons.Rounded.AutoAwesomeMosaic)
                    InamiRowText("Use the automatic cover", "Made from the first songs")
                }
            }
        }
    }
}

@Composable
private fun CoverChoice(cover: String, number: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier
            .aspectRatio(1f)
            .clip(InamiArtworkShapes.thumbnail)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected },
    ) {
        ArtworkImage(cover, contentDescription = "Cover $number", modifier = Modifier.fillMaxSize(), shape = InamiArtworkShapes.thumbnail)
        if (selected) {
            Surface(
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(24.dp),
                shape = badgeShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.padding(4.dp)) }
        }
    }
}

private const val CoversPerRow = 4
private const val MaxCovers = 12
