package com.tanos.inami.feature.library.taildrive

import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.NowPlayingArtworkOverlay
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.TaildriveFolder
import com.tanos.inami.model.TaildriveFolderKind
import com.tanos.inami.model.TaildrivePath
import com.tanos.inami.model.TaildriveTransfer

@Composable
internal fun FolderSourceButton(
    label: String,
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val height = ButtonDefaults.ExtraSmallContainerHeight
    FilledTonalButton(
        onClick = {
            haptic.screenTransition()
            onClick()
        },
        shapes = buttonShapesFor(height),
        contentPadding = ButtonDefaults.contentPaddingFor(height),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
        modifier = modifier
            .heightIn(min = height)
            .semantics { contentDescription = description },
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
        Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        Text(label, style = ButtonDefaults.textStyleFor(height))
    }
}

@Composable
internal fun TaildriveBreadcrumbs(
    path: TaildrivePath,
    onJump: (TaildrivePath) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val crumbs = remember(path) { (0..path.depth).map { TaildrivePath(path.segments.take(it)) } }
    val listState = rememberLazyListState()
    LaunchedEffect(crumbs.size) { listState.animateScrollToItem(crumbs.lastIndex) }
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(crumbs, key = { _, crumb -> crumb.key }) { index, crumb ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (index > 0) {
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                val current = index == crumbs.lastIndex
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        onJump(crumb)
                    },
                    enabled = !current,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(
                        text = if (crumb.depth == 0) "Taildrive" else crumb.name,
                        fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { if (current) contentDescription = "Current folder ${crumb.name}" },
                    )
                }
            }
        }
    }
}

@Composable
internal fun TaildriveFolderHeader(
    title: String,
    songCount: Int,
    artworkUrl: String?,
    folderTransfer: TaildriveTransfer?,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onSaveFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(
                model = artworkUrl,
                contentDescription = null,
                shape = InamiArtworkShapes.tile,
                modifier = Modifier.size(88.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    text = if (songCount == 1) "1 song" else "$songCount songs",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = {
                    haptic.microDialPrecision()
                    onPlay()
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Play")
            }
            FilledTonalButton(
                onClick = {
                    haptic.screenTransition()
                    onShuffle()
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Shuffle")
            }
            val saving = folderTransfer is TaildriveTransfer.Queued || folderTransfer is TaildriveTransfer.Running
            InamiTooltip("Save folder to this device") {
                FilledTonalIconButton(
                    onClick = {
                        haptic.quickClick()
                        onSaveFolder()
                    },
                    enabled = !saving,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.SaveAlt, contentDescription = "Save folder to this device")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TaildriveFolderTransferCard(
    transfer: TaildriveTransfer?,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val visible = transfer != null && transfer !is TaildriveTransfer.Completed
    val lastTransfer = rememberLastShown(transfer.takeIf { visible })
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
        modifier = modifier,
    ) {
        val shown = lastTransfer ?: return@AnimatedVisibility
        val failed = shown as? TaildriveTransfer.Failed
        Surface(
            shape = cardShapes.extraLarge,
            color = if (failed != null) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
            onClick = onOpenDownloads,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(
                        if (failed != null) Icons.Rounded.ErrorOutline else Icons.Rounded.SaveAlt,
                        contentDescription = null,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = when (shown) {
                                is TaildriveTransfer.Failed -> "Saving stopped"
                                is TaildriveTransfer.Queued -> if (shown.retrying) "Waiting to reconnect" else "Waiting to save"
                                else -> "Saving this folder"
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = when (shown) {
                                is TaildriveTransfer.Failed -> shown.message
                                is TaildriveTransfer.Running -> transferStatus(shown)
                                is TaildriveTransfer.Queued -> if (shown.retrying) {
                                    "The connection dropped. Inami tries again on its own."
                                } else {
                                    "Starts when a connection is available."
                                }
                                is TaildriveTransfer.Completed -> ""
                            },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (failed != null) {
                        TextButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text("Retry") }
                    } else {
                        InamiTooltip("Cancel saving") {
                            IconButton(onClick = onCancel, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cancel saving")
                            }
                        }
                    }
                }
                val progress = (shown as? TaildriveTransfer.Running)?.progress
                if (progress != null) {
                    LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                } else if (failed == null) {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

private fun transferStatus(running: TaildriveTransfer.Running): String {
    val percent = running.progress?.let { " · ${(it * 100).toInt()}%" }.orEmpty()
    return if (running.filesTotal > 1) {
        "${running.filesDone} of ${running.filesTotal} songs saved$percent"
    } else {
        (running.status ?: "Saving") + percent
    }
}

@Composable
internal fun TaildriveFolderRow(
    folder: TaildriveFolder,
    index: Int,
    count: Int,
    transfer: TaildriveTransfer?,
    onOpen: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SegmentedListItem(index = index, count = count, modifier = modifier, onClick = onOpen, onClickLabel = "Open") {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer, cardShapes.medium),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = folder.kind.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(folder.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = folder.kind.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TransferIndicator(transfer = transfer?.takeUnless { it is TaildriveTransfer.Completed }, saved = false)
        InamiTooltip("More for ${folder.name}") {
            IconButton(onClick = onMore, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More for ${folder.name}")
            }
        }
    }
}

@Composable
internal fun TaildriveSongRow(
    song: TaildriveSongItem,
    index: Int,
    count: Int,
    artworkUrl: String?,
    saved: Boolean,
    transfer: TaildriveTransfer?,
    preparing: Boolean,
    playing: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val motion = InamiMotion.current
    val details = remember(song.key) {
        listOfNotNull(
            song.label.artist.takeIf(String::isNotBlank),
            song.file.name.substringAfterLast('.', "").uppercase().takeIf(String::isNotBlank),
            song.file.sizeBytes.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(context, it) },
        ).joinToString(" · ")
    }
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier,
        onClick = onClick,
        onClickLabel = "Play",
        containerColor = if (playing) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Box(Modifier.size(48.dp)) {
            ArtworkImage(
                model = artworkUrl,
                contentDescription = null,
                shape = InamiArtworkShapes.thumbnail,
                modifier = Modifier.size(48.dp),
                fallbackIcon = {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                },
            )
            if (playing) {
                NowPlayingArtworkOverlay(playing = isPlaying, shape = InamiArtworkShapes.thumbnail, modifier = Modifier.size(48.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = song.label.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            AnimatedContent(
                targetState = preparing,
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                label = "taildriveSongDetails",
            ) { isPreparing ->
                Text(
                    text = if (isPreparing) "Saving, then playing…" else details,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isPreparing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TransferIndicator(transfer = transfer?.takeUnless { it is TaildriveTransfer.Completed }, saved = saved)
        InamiTooltip("More for ${song.label.title}") {
            IconButton(onClick = onMore, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More for ${song.label.title}")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TransferIndicator(transfer: TaildriveTransfer?, saved: Boolean) {
    val motion = InamiMotion.current
    val state = when {
        transfer is TaildriveTransfer.Running -> IndicatorState.Running(transfer.progress)
        transfer is TaildriveTransfer.Queued -> IndicatorState.Waiting
        transfer is TaildriveTransfer.Failed -> IndicatorState.Failed
        saved -> IndicatorState.Saved
        else -> IndicatorState.None
    }
    AnimatedContent(
        targetState = state,
        contentKey = { it::class },
        transitionSpec = {
            (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.6f)) togetherWith
                (fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.6f))
        },
        label = "taildriveTransfer",
    ) { shown ->
        when (shown) {
            is IndicatorState.Running -> Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                val progress = shown.progress
                if (progress != null) {
                    CircularWavyProgressIndicator(progress = { progress }, modifier = Modifier.size(24.dp))
                } else {
                    LoadingIndicator(Modifier.size(28.dp))
                }
            }
            IndicatorState.Waiting -> Icon(
                Icons.Rounded.Schedule,
                contentDescription = "Waiting to save",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            IndicatorState.Failed -> Icon(
                Icons.Rounded.ErrorOutline,
                contentDescription = "Saving failed",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(22.dp),
            )
            IndicatorState.Saved -> Icon(
                Icons.Rounded.DownloadDone,
                contentDescription = "Saved on this device",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            IndicatorState.None -> Spacer(Modifier.size(0.dp))
        }
    }
}

private sealed interface IndicatorState {
    data class Running(val progress: Float?) : IndicatorState
    data object Waiting : IndicatorState
    data object Failed : IndicatorState
    data object Saved : IndicatorState
    data object None : IndicatorState
}

internal val TaildriveFolderKind.icon: ImageVector
    get() = when (this) {
        TaildriveFolderKind.TAILNET -> Icons.Rounded.Hub
        TaildriveFolderKind.MACHINE -> Icons.Rounded.Computer
        TaildriveFolderKind.SHARE -> Icons.Rounded.FolderShared
        TaildriveFolderKind.FOLDER -> Icons.Rounded.Folder
    }

internal val TaildriveFolderKind.label: String
    get() = when (this) {
        TaildriveFolderKind.TAILNET -> "Tailnet"
        TaildriveFolderKind.MACHINE -> "Device"
        TaildriveFolderKind.SHARE -> "Shared folder"
        TaildriveFolderKind.FOLDER -> "Folder"
    }
