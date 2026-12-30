package com.tanos.inami.feature.widget.studio

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.rounded.DeleteForever
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.feature.widget.R
import com.tanos.inami.feature.widget.data.TrashedStyle
import com.tanos.inami.feature.widget.data.WidgetStudioSettings
import com.tanos.inami.feature.widget.data.WidgetStudioState
import com.tanos.inami.feature.widget.data.defaultLayout
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetFamily
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.model.WidgetStyle
import java.util.concurrent.TimeUnit

/** Pick a size, pick a look, see it big, add it. What is on the home screen already waits below. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StudioHomeScreen(
    viewModel: WidgetStudioViewModel,
    studio: WidgetStudioState,
    installed: Map<Int, WidgetFamily>,
    snapshot: NowPlayingSnapshot,
    onClose: (() -> Unit)?,
) {
    val haptic = LocalHapticController.current
    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val pick by viewModel.pick.collectAsStateWithLifecycle()
    val shownSong = snapshot.takeIf { it.hasMedia } ?: viewModel.previewSnapshot()
    val looks = remember(studio.presets, pick.family) { looksOf(pick.family, studio.presets) }
    val look = looks.firstOrNull { it.id == pick.lookId } ?: looks.first()
    val placed = remember(installed, studio.instances) {
        installed.toSortedMap().map { (id, family) ->
            PlacedWidget(id, family, studio.instances[id] ?: WidgetPresets.defaultFor(family.defaultLayout()))
        }
    }

    StudioMessages(viewModel, snackbar)

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.studio_widgets)) },
                subtitle = { Text(stringResource(R.string.studio_your_music_on_the_home_screen)) },
                navigationIcon = {
                    if (onClose != null) InamiTooltip(stringResource(R.string.studio_back)) {
                        IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.studio_back))
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = PageBottomPadding)) {
            item(key = "stage") {
                WidgetStage(
                    look = look,
                    snapshot = shownSong,
                    viewModel = viewModel,
                    onAdd = { viewModel.pin(pick.family, look) },
                    onCustomize = { viewModel.openPreset(look) },
                    onDelete = { viewModel.deletePreset(look) }.takeUnless { WidgetPresets.isBuiltIn(look.id) },
                    modifier = Modifier.padding(horizontal = PagePadding),
                )
            }
            item(key = "sizes") {
                InamiConnectedChoiceGroup(
                    options = WidgetFamily.entries,
                    selected = pick.family,
                    onSelect = viewModel::pickFamily,
                    label = { it.label },
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 16.dp),
                )
            }
            item(key = "looks") {
                LookStrip(looks, look, shownSong, viewModel, Modifier.padding(top = 12.dp)) { chosen ->
                    haptic.quickClick()
                    viewModel.pickLook(chosen)
                }
            }
            if (placed.isNotEmpty()) placedWidgets(placed, shownSong, viewModel)
            item(key = "progress") {
                ProgressRefresh(studio.settings.progressRefreshSec, viewModel::setProgressRefresh)
            }
            if (studio.trash.isNotEmpty()) deletedLooks(studio.trash, viewModel)
        }
    }
}

private data class PlacedWidget(val id: Int, val family: WidgetFamily, val style: WidgetStyle)

private fun LazyListScope.placedWidgets(placed: List<PlacedWidget>, snapshot: NowPlayingSnapshot, viewModel: WidgetStudioViewModel) {
    item(key = "placed") { StudioHeader(stringResource(R.string.studio_on_your_home_screen)) }
    itemsIndexed(placed, key = { _, widget -> "widget-${widget.id}" }) { index, widget ->
        val haptic = LocalHapticController.current
        SegmentedListItem(
            index = index,
            count = placed.size,
            onClick = {
                haptic.quickClick()
                viewModel.customizeWidget(widget.id)
            },
            onClickLabel = stringResource(R.string.studio_customize),
            modifier = Modifier.studioRow(this),
        ) {
            Box(Modifier.size(ThumbnailSize), contentAlignment = Alignment.Center) {
                WidgetPreview(widget.style, snapshot, widget.family.typicalSize(), viewModel.artwork, Modifier.fillMaxSize())
            }
            StudioRowText(widget.style.displayName(), "${widget.family.label} · ${widget.family.cellsWide}×${widget.family.cellsHigh}")
            Icon(Icons.Rounded.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProgressRefresh(seconds: Int, onChange: (Int) -> Unit) {
    Column {
        StudioHeader(stringResource(R.string.studio_progress_line))
        SegmentedListItem(index = 0, count = 1, modifier = Modifier.padding(horizontal = PagePadding)) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(if (seconds == 0) R.string.studio_the_line_stays_still else R.string.studio_moves_every, seconds),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                InamiConnectedChoiceGroup(
                    options = WidgetStudioSettings.PROGRESS_REFRESH_OPTIONS,
                    selected = seconds,
                    onSelect = onChange,
                    label = { if (it == 0) "Off" else "$it s" },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    maxPerLine = WidgetStudioSettings.PROGRESS_REFRESH_OPTIONS.size,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.deletedLooks(trash: List<TrashedStyle>, viewModel: WidgetStudioViewModel) {
    item(key = "deleted") {
        val haptic = LocalHapticController.current
        var confirming by rememberSaveable { mutableStateOf(false) }
        Row(Modifier.padding(end = PagePadding), verticalAlignment = Alignment.CenterVertically) {
            StudioHeader(stringResource(R.string.studio_recently_deleted), Modifier.weight(1f))
            TextButton(onClick = { haptic.quickClick(); confirming = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.studio_empty)) }
        }
        if (confirming) {
            DeleteForGoodDialog(
                title = pluralStringResource(R.plurals.studio_empty_question, trash.size, trash.size),
                onConfirm = {
                    confirming = false
                    viewModel.emptyTrash()
                },
                onDismiss = { confirming = false },
            )
        }
    }
    itemsIndexed(trash, key = { _, item -> "trash-${item.style.id}" }) { index, item ->
        val haptic = LocalHapticController.current
        var confirming by rememberSaveable { mutableStateOf(false) }
        if (confirming) {
            DeleteForGoodDialog(
                title = stringResource(R.string.studio_delete_question, item.style.displayName()),
                onConfirm = {
                    confirming = false
                    viewModel.deleteForever(item.style.id)
                },
                onDismiss = { confirming = false },
            )
        }
        val days = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - item.deletedAt).toInt().coerceAtLeast(0)
        val age = if (days == 0) stringResource(R.string.studio_today) else pluralStringResource(R.plurals.studio_days_ago, days, days)
        SegmentedListItem(index = index, count = trash.size, modifier = Modifier.studioRow(this)) {
            StudioRowText(
                item.style.displayName(),
                "${stringResource(if (item.fromWidget) R.string.studio_removed_widget else R.string.studio_your_look)} · $age",
            )
            InamiTooltip(stringResource(R.string.studio_restore)) {
                IconButton(onClick = { haptic.quickClick(); viewModel.restore(item.style.id) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Restore, contentDescription = stringResource(R.string.studio_restore))
                }
            }
            InamiTooltip(stringResource(R.string.studio_delete_forever)) {
                IconButton(onClick = { haptic.quickClick(); confirming = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.studio_delete_forever))
                }
            }
        }
    }
}

@Composable
private fun DeleteForGoodDialog(title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    InamiConfirmDialog(
        title = title,
        text = stringResource(R.string.studio_cannot_undo),
        confirmLabel = stringResource(R.string.studio_delete_forever),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        icon = Icons.Rounded.DeleteForever,
        destructive = true,
    )
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.StudioRowText(title: String, detail: String) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StudioMessages(viewModel: WidgetStudioViewModel, snackbar: SnackbarHostState) {
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            when (message) {
                is StudioMessage.Deleted -> {
                    val result = snackbar.showSnackbar("Deleted ${message.style.displayName()}", actionLabel = "Undo", withDismissAction = true)
                    if (result == SnackbarResult.ActionPerformed) viewModel.restore(message.style.id)
                }
                is StudioMessage.PresetSaved -> snackbar.showSnackbar("Saved ${message.name}")
                is StudioMessage.Applied -> snackbar.showSnackbar("Applied ${message.name}")
                StudioMessage.PinRequested -> snackbar.showSnackbar("Confirm on your home screen to place it")
                StudioMessage.PinUnsupported -> snackbar.showSnackbar("Your launcher can't add widgets from apps. Long-press the home screen instead.")
            }
        }
    }
}

@Composable
private fun Modifier.studioRow(scope: androidx.compose.foundation.lazy.LazyItemScope): Modifier = with(scope) {
    val motion = InamiMotion.current
    this@studioRow
        .animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.fastEffects())
        .fillMaxWidth()
        .padding(horizontal = PagePadding, vertical = 1.dp)
}

internal val PagePadding = 16.dp
/** Room for the mini player, which floats over the page inside the app. */
private val PageBottomPadding = 120.dp
private val ThumbnailSize = DpSize(96.dp, 64.dp)
