package com.tanos.inami.feature.shell.settings.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.LibraryCleanup
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.songinfo.grouped
import com.tanos.inami.feature.shell.storage.formatBytes

private enum class CleanupLook { COUNTING, CLEAN, TILES }

/** Everything that can be tidied, each kind with its size and its one action. Duplicates only join while they are looked for. */
@Composable
internal fun LibraryCleanupSection(
    cleanup: LibraryCleanup?,
    duplicatesHidden: Boolean,
    check: DuplicateCheck,
    emptyingBin: Boolean,
    onCheckDuplicates: () -> Unit,
    onShowMissing: () -> Unit,
    onOpenBin: () -> Unit,
    onEmptyBin: () -> Unit,
) {
    val motion = InamiMotion.current
    var confirming by rememberSaveable { mutableStateOf(false) }
    val duplicates = if (duplicatesHidden) cleanup?.duplicates ?: 0 else 0
    val look = when {
        cleanup == null -> CleanupLook.COUNTING
        duplicates == 0 && cleanup.missing == 0 && cleanup.recycled == 0 -> CleanupLook.CLEAN
        else -> CleanupLook.TILES
    }
    AnimatedContent(targetState = look, transitionSpec = motion.crossfade(), label = "libraryCleanup") { shown ->
        when (shown) {
            CleanupLook.COUNTING -> CleanCard(counting = true, check, onCheckDuplicates = null)
            CleanupLook.CLEAN -> CleanCard(counting = false, check, onCheckDuplicates.takeIf { duplicatesHidden })
            CleanupLook.TILES -> CleanupTiles(
                cleanup ?: LibraryCleanup(), duplicatesHidden, check, emptyingBin,
                onCheckDuplicates, onShowMissing, onOpenBin, onEmpty = { confirming = true },
            )
        }
    }
    if (confirming && cleanup != null && cleanup.recycled > 0) {
        EmptyBinDialog(cleanup, onConfirm = { confirming = false; onEmptyBin() }, onDismiss = { confirming = false })
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CleanCard(counting: Boolean, check: DuplicateCheck, onCheckDuplicates: (() -> Unit)?) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    Surface(shape = cardShapes.extraLarge, color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MorphingShapeBadge(
                from = MaterialShapes.Cookie9Sided,
                to = MaterialShapes.SoftBurst,
                morphed = check == DuplicateCheck.RUNNING,
                color = colors.secondaryContainer,
                modifier = Modifier.size(56.dp),
            ) {
                if (counting) {
                    LoadingIndicator(Modifier.size(32.dp), color = colors.onSecondaryContainer)
                } else {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onSecondaryContainer)
                }
            }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Text(
                    stringResource(if (counting) R.string.library_counting else R.string.library_all_clean),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
                if (!counting) {
                    Text(
                        check.told() ?: stringResource(R.string.library_all_clean_detail),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (onCheckDuplicates != null) {
                val again = stringResource(R.string.shell_check_again)
                val busy = check == DuplicateCheck.RUNNING
                InamiTooltip(again) {
                    FilledTonalIconButton(
                        onClick = { haptic.quickClick(); onCheckDuplicates() },
                        enabled = !busy,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        if (busy) LoadingIndicator(Modifier.size(24.dp)) else Icon(Icons.Rounded.Refresh, contentDescription = again)
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanupTiles(
    cleanup: LibraryCleanup,
    duplicatesHidden: Boolean,
    check: DuplicateCheck,
    emptyingBin: Boolean,
    onCheckDuplicates: () -> Unit,
    onShowMissing: () -> Unit,
    onOpenBin: () -> Unit,
    onEmpty: () -> Unit,
) {
    val outer = cardShapes.extraLarge
    val inner = cardShapes.small
    val stacked = LocalDensity.current.fontScale > 1.25f
    val missing = @Composable { shape: CornerBasedShape, modifier: Modifier -> MissingTile(cleanup.missing, shape, modifier, onShowMissing) }
    val bin = @Composable { shape: CornerBasedShape, modifier: Modifier -> BinTile(cleanup, emptyingBin, shape, modifier, onOpenBin, onEmpty) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TileGap)) {
        if (duplicatesHidden) {
            DuplicatesTile(cleanup, check, outer.copy(bottomStart = inner.bottomStart, bottomEnd = inner.bottomEnd), onCheckDuplicates)
        }
        val top = if (duplicatesHidden) inner else outer
        if (stacked) {
            missing(inner.copy(topStart = top.topStart, topEnd = top.topEnd), Modifier.fillMaxWidth())
            bin(outer.copy(topStart = inner.topStart, topEnd = inner.topEnd), Modifier.fillMaxWidth())
        } else {
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                missing(inner.copy(topStart = top.topStart, bottomStart = outer.bottomStart), Modifier.weight(1f).fillMaxHeight())
                bin(inner.copy(topEnd = top.topEnd, bottomEnd = outer.bottomEnd), Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun DuplicatesTile(cleanup: LibraryCleanup, check: DuplicateCheck, shape: CornerBasedShape, onCheck: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val any = cleanup.duplicates > 0
    Tile(shape, if (any) colors.secondaryContainer else colors.surfaceContainer, if (any) colors.onSecondaryContainer else colors.onSurface) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                TileHead(Icons.Filled.FilterNone, stringResource(R.string.library_duplicates))
                TileCount(cleanup.duplicates)
                TileDetail(
                    check.told() ?: if (any) {
                        stringResource(R.string.library_duplicates_size, formatBytes(context, cleanup.duplicateBytes))
                    } else {
                        stringResource(R.string.library_no_duplicates)
                    },
                )
            }
            TileButton(stringResource(R.string.shell_check_again), busy = check == DuplicateCheck.RUNNING, onClick = onCheck)
        }
    }
}

@Composable
private fun MissingTile(missing: Int, shape: CornerBasedShape, modifier: Modifier, onShow: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val any = missing > 0
    Tile(shape, if (any) colors.tertiaryContainer else colors.surfaceContainer, if (any) colors.onTertiaryContainer else colors.onSurface, modifier) {
        TileHead(Icons.Rounded.MusicOff, stringResource(R.string.library_missing_files))
        TileCount(missing)
        TileDetail(stringResource(if (any) R.string.library_missing_in_playlists else R.string.library_missing_none))
        if (any) {
            Spacer(Modifier.weight(1f))
            TileButton(stringResource(R.string.library_show), Modifier.fillMaxWidth().padding(top = 12.dp), onClick = onShow)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BinTile(
    cleanup: LibraryCleanup,
    emptying: Boolean,
    shape: CornerBasedShape,
    modifier: Modifier,
    onOpen: () -> Unit,
    onEmpty: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val any = cleanup.recycled > 0
    Tile(shape, if (any) colors.surfaceContainerHighest else colors.surfaceContainer, colors.onSurface, modifier) {
        TileHead(Icons.Rounded.Delete, stringResource(R.string.library_recycling_bin))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { TileCount(cleanup.recycled) }
            if (any) {
                val look = stringResource(R.string.library_look_inside)
                InamiTooltip(look) {
                    IconButton(onClick = { haptic.quickClick(); onOpen() }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = look)
                    }
                }
            }
        }
        TileDetail(if (any) formatBytes(context, cleanup.recycledBytes) else stringResource(R.string.library_bin_empty))
        if (any) {
            Spacer(Modifier.weight(1f))
            TileButton(stringResource(R.string.library_empty), Modifier.fillMaxWidth().padding(top = 12.dp), busy = emptying, onClick = onEmpty)
        }
    }
}

@Composable
private fun Tile(
    shape: CornerBasedShape,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    body: @Composable ColumnScope.() -> Unit,
) {
    val fill by animateColorAsState(container, InamiMotion.current.effects(), label = "cleanupTile")
    Surface(shape = shape, color = fill, contentColor = content, modifier = modifier) { Column(Modifier.padding(16.dp), content = body) }
}

@Composable
private fun TileHead(icon: ImageVector, title: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(title, style = MaterialTheme.typography.titleSmallEmphasized)
    }
}

@Composable
private fun TileCount(count: Int) {
    AnimatedContent(targetState = count, transitionSpec = InamiMotion.current.crossfade(), label = "cleanupCount") { shown ->
        Text(shown.grouped(), style = MaterialTheme.typography.headlineLargeEmphasized.tabularFigures(), modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun TileDetail(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TileButton(label: String, modifier: Modifier = Modifier, busy: Boolean = false, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = { haptic.quickClick(); onClick() },
        enabled = !busy,
        shapes = ButtonDefaults.shapes(),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.surfaceContainerLowest,
            contentColor = colors.onSurface,
            disabledContainerColor = colors.surfaceContainerLowest,
            disabledContentColor = colors.onSurfaceVariant,
        ),
        modifier = modifier,
    ) {
        if (busy) LoadingIndicator(Modifier.padding(end = 8.dp).size(20.dp), color = colors.primary)
        Text(label)
    }
}

@Composable
private fun DuplicateCheck.told(): String? = when (this) {
    DuplicateCheck.NONE, DuplicateCheck.RUNNING -> null
    DuplicateCheck.DONE -> stringResource(R.string.library_checked_now)
    DuplicateCheck.FAILED -> stringResource(R.string.library_check_failed)
}

@Composable
private fun EmptyBinDialog(cleanup: LibraryCleanup, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { haptic.elasticBounce() }
    val songs = pluralStringResource(R.plurals.library_songs, cleanup.recycled, cleanup.recycled.grouped())
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = colors.error) },
        title = { Text(stringResource(R.string.storage_empty_the_recycling_bin)) },
        text = { Text(stringResource(R.string.storage_will_be_deleted_from_your_phone_for, songs, formatBytes(context, cleanup.recycledBytes))) },
        confirmButton = {
            Button(
                onClick = { haptic.quickClick(); onConfirm() },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
            ) { Text(stringResource(R.string.storage_delete_for_good)) }
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.storage_keep_them)) }
        },
    )
}

private val TileGap = 4.dp
