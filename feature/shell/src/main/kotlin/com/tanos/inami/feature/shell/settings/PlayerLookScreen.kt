package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.connectedButtonShapes
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.feature.player.PlayerLookPreviewHost
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.SavedPlayerLook
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.resetArea
import com.tanos.inami.model.sectionIsDefault
import com.tanos.inami.model.withPlayerLook
import kotlin.math.min
import kotlinx.coroutines.launch

private val FrameCornerMax = 32.dp
private const val FRAME_CORNER_SHARE = 0.1f
private val CompactBreakpoint = 600.dp
private val ExpandedBreakpoint = 840.dp
private val FixedPanelWidth = 360.dp

private val HalfSheetFraction = 0.42f
private val FullStripFraction = 0.25f
private val PreviewReserve = 160.dp
private val ZoomedPreviewReserve = 96.dp
private val SheetFloor = 132.dp

private const val ZoomFill = 1f
private val ZoomCorner = 20.dp

@Composable
internal fun PlayerLookScreen(
    settings: AppSettings,
    look: PlayerLookSnapshot,
    active: ActiveLook,
    canUndo: Boolean,
    canRedo: Boolean,
    edited: Boolean,
    undoLabels: List<String>,
    baseline: PlayerLookSnapshot?,
    presets: List<PlayerLookPreset>,
    savedLooks: List<SavedPlayerLook>,
    customLook: PlayerLookSnapshot?,
    songTitle: String,
    songArtist: String,
    artworkUri: String?,
    palette: ArtworkPalette?,
    onEdit: ((PlayerLookSnapshot) -> PlayerLookSnapshot) -> Unit,
    onUndo: () -> Unit,
    onUndoSteps: (Int) -> Unit,
    onRedo: () -> Unit,
    onRevert: () -> Unit,
    onApplyPreset: (PlayerLookPreset) -> Unit,
    onApplySaved: (SavedPlayerLook) -> Unit,
    onApplyCustom: (PlayerLookSnapshot) -> Unit,
    onSaveCurrent: (String) -> Unit,
    onImportLook: (String, PlayerLookSnapshot) -> Unit,
    onRenameSaved: (String, String) -> Unit,
    onDeleteSaved: (String) -> Unit,
    onOpenProgressStyles: () -> Unit,
    onSwitchToSimple: () -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val vendor = look.uiPreset != UiPreset.DEFAULT
    val sections = if (vendor) listOf(PlayerLookSection.OPTIONS) else PlayerLookSection.playerSections
    var section by rememberSaveable { mutableStateOf(PlayerLookSection.TOP_BAR) }
    var stop by rememberSaveable { mutableStateOf(LookSheetStop.PEEK) }
    var playing by rememberSaveable { mutableStateOf(true) }
    var longTitle by rememberSaveable { mutableStateOf(false) }
    var noArtwork by rememberSaveable { mutableStateOf(false) }
    var lyrics by rememberSaveable { mutableStateOf(false) }
    var gallery by rememberSaveable { mutableStateOf(false) }
    var savePrompt by rememberSaveable { mutableStateOf(false) }
    var saveAsNew by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<SavedPlayerLook?>(null) }
    var deleting by remember { mutableStateOf<SavedPlayerLook?>(null) }
    var draft by remember { mutableStateOf<PlayerLookSnapshot?>(null) }
    var comparing by remember { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val editor = remember(look, onEdit) { LookEditor(look, onEdit) { draft = it } }
    val previewLook = draft ?: look

    LaunchedEffect(look) { draft = null }

    LaunchedEffect(vendor) {
        if (vendor) {
            section = PlayerLookSection.OPTIONS
        } else if (section == PlayerLookSection.OPTIONS) {
            section = PlayerLookSection.TOP_BAR
        }
    }

    fun select(next: PlayerLookSection) {
        if (next != section) {
            haptic.quickClick()
            section = next
        }
        if (stop == LookSheetStop.PEEK) stop = LookSheetStop.HALF
    }

    val previewTitle = if (longTitle) stringResource(R.string.settings_extended_nightcore_remix_deluxe_edition, songTitle) else songTitle
    val previewArtwork = if (noArtwork) null else artworkUri
    val shownLook = if (comparing && baseline != null) baseline else previewLook
    val hostLook = if (lyrics) shownLook.copy(playerAlwaysShowLyrics = true) else shownLook

    val header: @Composable () -> Unit = {
        Column {
            LookHeader(
                active = active,
                edited = edited,
                canUndo = canUndo,
                canRedo = canRedo,
                undoLabels = undoLabels,
                comparing = comparing,
                canCompare = baseline != null && edited,
                onCompare = { pressed -> comparing = pressed },
                playing = playing,
                longTitle = longTitle,
                noArtwork = noArtwork,
                lyrics = lyrics,
                onUndo = { haptic.quickClick(); onUndo() },
                onUndoSteps = { steps -> haptic.quickClick(); onUndoSteps(steps) },
                onRedo = { haptic.quickClick(); onRedo() },
                onRevert = { haptic.quickClick(); onRevert() },
                onTogglePlaying = { haptic.quickClick(); playing = !playing },
                onToggleLongTitle = { haptic.quickClick(); longTitle = !longTitle },
                onToggleArtwork = { haptic.quickClick(); noArtwork = !noArtwork },
                onToggleLyrics = { haptic.quickClick(); lyrics = !lyrics },
                onOpenGallery = { haptic.quickClick(); gallery = true },
                onSave = { haptic.quickClick(); saveAsNew = false; savePrompt = true },
                onSaveAsNew = { haptic.quickClick(); saveAsNew = true; savePrompt = true },
                onSwitchToSimple = onSwitchToSimple,
            )
            LookSectionChips(sections = sections, selected = section, onSelect = ::select)
        }
    }

    val body: @Composable (Modifier) -> Unit = { bodyModifier ->
        LookBody(
            section = section,
            vendor = vendor,
            modifier = bodyModifier,
            editor = editor,
            onOpenProgressStyles = onOpenProgressStyles,
            onJump = ::select,
        )
    }

    val preview: @Composable (Modifier) -> Unit = { previewModifier ->
        PreviewFrame(
            look = hostLook,
            settings = settings,
            title = previewTitle,
            artist = songArtist,
            artworkUri = previewArtwork,
            palette = palette,
            playing = playing,
            outline = if (comparing) null else section,
            zoom = stop == LookSheetStop.FULL,
            onTarget = ::select,
            modifier = previewModifier,
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(contentPadding),
    ) {
        val wide = maxWidth >= CompactBreakpoint
        val expanded = maxWidth >= ExpandedBreakpoint
        if (wide) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    PlayerLookPresetRail(
                        presets = presets,
                        selected = active.preset,
                        onApply = onApplyPreset,
                    )
                    preview(Modifier.weight(1f).fillMaxWidth())
                }
                Surface(
                    modifier = if (expanded) {
                        Modifier.width(FixedPanelWidth).fillMaxHeight()
                    } else {
                        Modifier.weight(1f).fillMaxHeight()
                    },
                    shape = cardShapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column {
                        header()
                        body(Modifier.weight(1f))
                    }
                }
            }
        } else {
            val screenHeight = maxHeight
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            Column(Modifier.fillMaxSize()) {
                preview(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                CompositionLocalProvider(LocalLookBottomInset provides navBottom) {
                    PlayerLookControlsSheet(
                        stop = stop,
                        // The preview keeps a usable strip at every stop; a short window shrinks the sheet, not it.
                        halfHeight = minOf(screenHeight * HalfSheetFraction, screenHeight - PreviewReserve).coerceAtLeast(SheetFloor),
                        fullHeight = minOf(screenHeight * (1f - FullStripFraction), screenHeight - ZoomedPreviewReserve).coerceAtLeast(SheetFloor),
                        onStopChange = { stop = it },
                        header = header,
                        body = body,
                    )
                }
            }
        }
    }

    if (gallery) {
        PlayerLookGallerySheet(
            active = active,
            savedLooks = savedLooks,
            presets = presets,
            customLook = customLook,
            settings = settings,
            title = songTitle,
            artist = songArtist,
            artworkUri = artworkUri,
            palette = palette,
            controlStyle = look.playerStyle.controlStyle,
            onSelectLayout = { style ->
                haptic.pillTabSwitch()
                onEdit {
                    it.copy(uiPreset = UiPreset.DEFAULT, playerStyle = it.playerStyle.copy(controlStyle = style))
                }
            },
            onDismiss = { gallery = false },
            onSaveCurrent = {
                gallery = false
                saveAsNew = false
                savePrompt = true
            },
            onApplyPreset = { preset ->
                gallery = false
                onApplyPreset(preset)
            },
            onApplySaved = { saved ->
                gallery = false
                onApplySaved(saved)
            },
            onApplyCustom = { custom ->
                gallery = false
                onApplyCustom(custom)
            },
            onRenameSaved = { renaming = it },
            onDuplicateSaved = { saved ->
                haptic.successPulse()
                onImportLook(uniqueSavedName(saved.name, savedLooks), saved.look)
            },
            onShareSaved = { saved -> scope.launch { shareSavedPlayerLook(context, saved) } },
            onDeleteSaved = { deleting = it },
        )
    }
    if (savePrompt) {
        LookNameDialog(
            title = stringResource(R.string.settings_save_as_a_preset),
            intro = stringResource(R.string.settings_it_joins_the_presets_ready_to_come),
            icon = Icons.Rounded.BookmarkAdd,
            initial = when {
                saveAsNew -> uniqueSavedName(active.name(), savedLooks)
                active.isCustom -> stringResource(R.string.settings_my_look)
                else -> active.name()
            },
            takenNames = savedLooks.map { it.name },
            replaceAllowed = true,
            confirmLabel = stringResource(R.string.settings_save),
            onConfirm = { name ->
                haptic.successPulse()
                onSaveCurrent(name)
                savePrompt = false
            },
            onDismiss = { savePrompt = false },
        )
    }
    renaming?.let { saved ->
        LookNameDialog(
            title = stringResource(R.string.settings_rename_preset),
            intro = stringResource(R.string.settings_only_the_name_changes_the_look_stays),
            icon = Icons.Rounded.Edit,
            initial = saved.name,
            takenNames = savedLooks.filter { it.id != saved.id }.map { it.name },
            replaceAllowed = false,
            confirmLabel = stringResource(R.string.settings_rename),
            onConfirm = { name ->
                onRenameSaved(saved.id, name)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { saved ->
        ConfirmLookDialog(
            title = stringResource(R.string.settings_delete, saved.name),
            text = if (active.saved?.id == saved.id) {
                stringResource(R.string.settings_the_preset_is_removed_the_player_keeps)
            } else {
                stringResource(R.string.settings_the_preset_is_removed_from_your_presets)
            },
            confirm = stringResource(R.string.shell_delete),
            icon = Icons.Rounded.Delete,
            destructive = true,
            onConfirm = {
                haptic.heavyCameraShutter()
                onDeleteSaved(saved.id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

private fun uniqueSavedName(name: String, saved: List<SavedPlayerLook>): String {
    val taken = saved.map { it.name }.toSet()
    var candidate = "$name copy"
    var index = 2
    while (candidate in taken) {
        candidate = "$name copy $index"
        index += 1
    }
    return candidate
}

@Composable
private fun LookHeader(
    active: ActiveLook,
    edited: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    undoLabels: List<String>,
    comparing: Boolean,
    canCompare: Boolean,
    onCompare: (Boolean) -> Unit,
    playing: Boolean,
    longTitle: Boolean,
    noArtwork: Boolean,
    lyrics: Boolean,
    onUndo: () -> Unit,
    onUndoSteps: (Int) -> Unit,
    onRedo: () -> Unit,
    onRevert: () -> Unit,
    onTogglePlaying: () -> Unit,
    onToggleLongTitle: () -> Unit,
    onToggleArtwork: () -> Unit,
    onToggleLyrics: () -> Unit,
    onOpenGallery: () -> Unit,
    onSave: () -> Unit,
    onSaveAsNew: () -> Unit,
    onSwitchToSimple: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The look's name is the way into the gallery, so the name gets the room a separate button used to take.
            Column(
                Modifier
                    .weight(1f)
                    .clip(cardShapes.medium)
                    .clickable(onClickLabel = stringResource(R.string.settings_open_presets_and_saved_looks), role = Role.Button, onClick = onOpenGallery)
                    .padding(vertical = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        active.name(),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(
                        Icons.Rounded.Bookmarks,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 6.dp).size(18.dp),
                    )
                }
                Text(
                    when {
                        comparing -> stringResource(R.string.settings_before_the_changes)
                        edited -> stringResource(R.string.settings_edited)
                        else -> stringResource(R.string.settings_applied)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (edited || comparing) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            FilledTonalIconButton(
                onClick = onSwitchToSimple,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = stringResource(R.string.settings_simple_editor),
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            PreviewStateButton(
                playing = playing,
                longTitle = longTitle,
                noArtwork = noArtwork,
                lyrics = lyrics,
                onTogglePlaying = onTogglePlaying,
                onToggleLongTitle = onToggleLongTitle,
                onToggleArtwork = onToggleArtwork,
                onToggleLyrics = onToggleLyrics,
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp)) {
        // Below this width the four edit actions plus a worded Save no longer fit on one line.
        val compactSave = maxWidth < CompactSaveWidth
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LookActionGroup(
                canUndo = canUndo,
                canRedo = canRedo,
                edited = edited,
                canCompare = canCompare,
                comparing = comparing,
                undoLabels = undoLabels,
                onUndo = onUndo,
                onUndoSteps = onUndoSteps,
                onRedo = onRedo,
                onRevert = onRevert,
                onCompare = onCompare,
            )
            Spacer(Modifier.weight(1f))
            SaveSplitButton(onSave = onSave, onSaveAsNew = onSaveAsNew, onOpenLooks = onOpenGallery, compact = compactSave)
        }
        }
    }
}

private val CompactSaveWidth = 312.dp

private val HalfInset = 3.dp
private val DetailBottomInset = 6.5.dp

private val ButtonTarget = 48.dp
private val UndoRow = 36.dp
private val UndoHeader = 32.dp
private val UndoMenuPadding = 16.dp

/** The four edit actions as one connected group: 2dp seams, 48dp targets and tonal fills. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
private fun LookActionGroup(
    canUndo: Boolean,
    canRedo: Boolean,
    edited: Boolean,
    canCompare: Boolean,
    comparing: Boolean,
    undoLabels: List<String>,
    onUndo: () -> Unit,
    onUndoSteps: (Int) -> Unit,
    onRedo: () -> Unit,
    onRevert: () -> Unit,
    onCompare: (Boolean) -> Unit,
) {
    var historyOpen by remember { mutableStateOf(false) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            GroupActionButton(
                icon = Icons.AutoMirrored.Filled.Undo,
                description = if (undoLabels.size > 1) {
                    stringResource(R.string.settings_undo_last_change_hold_for_the_undo)
                } else {
                    stringResource(R.string.settings_undo_last_change)
                },
                enabled = canUndo,
                shape = connectedButtonShapes(0, 3).shape,
                pressedShape = connectedButtonShapes(0, 3).pressedShape,
                onClick = onUndo,
                onLongClick = if (undoLabels.size > 1) {
                    { historyOpen = true }
                } else {
                    null
                },
            )
            InamiDropdownMenu(
                expanded = historyOpen,
                onDismissRequest = { historyOpen = false },
                offset = DpOffset(
                    0.dp,
                    -(ButtonTarget + UndoMenuPadding + UndoHeader + UndoRow * undoLabels.size),
                ),
            ) {
                Text(
                    stringResource(R.string.settings_undo_history),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                )
                undoLabels.forEachIndexed { index, label ->
                    DropdownMenuItem(
                        modifier = Modifier.height(UndoRow),
                        text = {
                            Text(
                                label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingIcon = if (index == 0) {
                            {
                                Text(
                                    stringResource(R.string.settings_next),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            historyOpen = false
                            onUndoSteps(index + 1)
                        },
                    )
                }
            }
        }
        GroupActionButton(
            icon = Icons.AutoMirrored.Filled.Redo,
            description = stringResource(R.string.settings_redo_the_change),
            enabled = canRedo,
            shape = connectedButtonShapes(1, 3).shape,
            pressedShape = connectedButtonShapes(1, 3).pressedShape,
            onClick = onRedo,
        )
        GroupActionButton(
            icon = Icons.Rounded.SettingsBackupRestore,
            description = stringResource(R.string.settings_go_back_to_the_applied_look),
            enabled = edited,
            shape = connectedButtonShapes(2, 3).shape,
            pressedShape = connectedButtonShapes(2, 3).pressedShape,
            onClick = onRevert,
        )
        CompareActionButton(
            enabled = canCompare,
            pressed = comparing,
            onPressedChange = onCompare,
            shape = connectedButtonShapes(3, 3).shape,
            pressedShape = connectedButtonShapes(3, 3).pressedShape,
        )
    }
}

/** One segment of the header's group. Disabled segments lose their fill, so they never look active. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupActionButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    shape: Shape,
    pressedShape: Shape,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Surface(
        shape = if (pressed) pressedShape else shape,
        color = if (enabled) colors.secondaryContainer else colors.onSurface.copy(alpha = 0.10f),
        contentColor = if (enabled) colors.onSecondaryContainer else colors.onSurface.copy(alpha = 0.38f),
        modifier = Modifier
            .size(48.dp)
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                onLongClickLabel = onLongClick?.let { stringResource(R.string.settings_show_the_undo_history) },
                onLongClick = onLongClick,
                onClick = {
                    haptic.quickClick()
                    onClick()
                },
            )
            .semantics { contentDescription = description },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun CompareActionButton(
    enabled: Boolean,
    pressed: Boolean,
    onPressedChange: (Boolean) -> Unit,
    shape: Shape,
    pressedShape: Shape,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = if (pressed) pressedShape else shape,
        color = when {
            pressed -> colors.secondary
            enabled -> colors.secondaryContainer
            else -> colors.onSurface.copy(alpha = 0.10f)
        },
        contentColor = when {
            !enabled -> colors.onSurface.copy(alpha = 0.38f)
            pressed -> colors.onSecondary
            else -> colors.onSecondaryContainer
        },
        modifier = Modifier
            .size(48.dp)
            .then(
                if (enabled) {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                haptic.quickClick()
                                onPressedChange(true)
                                tryAwaitRelease()
                                onPressedChange(false)
                            },
                        )
                    }
                } else {
                    Modifier
                },
            )
            .semantics {
                contentDescription = "Hold to see the look you started from"
                stateDescription = if (pressed) "Showing the original look" else "Showing the edited look"
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Compare, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SaveSplitButton(
    onSave: () -> Unit,
    onSaveAsNew: () -> Unit,
    onOpenLooks: () -> Unit,
    compact: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val turn by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = motion.fastSpatial(),
        label = "saveChevron",
    )
    Box {
        SplitButtonLayout(
            leadingButton = {
                SplitButtonDefaults.TonalLeadingButton(
                    onClick = {
                        haptic.quickClick()
                        onSave()
                    },
                    modifier = Modifier.height(48.dp),
                ) {
                    if (compact) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = stringResource(R.string.settings_save_look), modifier = Modifier.size(20.dp))
                    } else {
                        Text(stringResource(R.string.settings_save), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                    }
                }
            },
            trailingButton = {
                SplitButtonDefaults.TonalTrailingButton(
                    checked = open,
                    onCheckedChange = { open = it },
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = stringResource(R.string.settings_more_save_options),
                        modifier = Modifier.size(18.dp).rotate(turn),
                    )
                }
            },
        )
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_save_as_new),
                onClick = {
                    open = false
                    onSaveAsNew()
                },
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_open_your_looks),
                onClick = {
                    open = false
                    onOpenLooks()
                },
            )
        }
    }
}

@Composable
private fun PreviewStateButton(
    playing: Boolean,
    longTitle: Boolean,
    noArtwork: Boolean,
    lyrics: Boolean,
    onTogglePlaying: () -> Unit,
    onToggleLongTitle: () -> Unit,
    onToggleArtwork: () -> Unit,
    onToggleLyrics: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilledTonalButton(
            onClick = { open = true },
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = Modifier
                .height(48.dp)
                .semantics { contentDescription = "Preview state: ${if (playing) "playing" else "paused"}" },
        ) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.settings_preview), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
        }
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(R.string.settings_preview),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_playing),
                selected = playing,
                onClick = { open = false; onTogglePlaying() },
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_long_title),
                selected = longTitle,
                onClick = { open = false; onToggleLongTitle() },
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_no_artwork),
                selected = noArtwork,
                onClick = { open = false; onToggleArtwork() },
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_lyrics_open),
                selected = lyrics,
                onClick = { open = false; onToggleLyrics() },
            )
        }
    }
}

@Composable
private fun LookSectionChips(
    sections: List<PlayerLookSection>,
    selected: PlayerLookSection,
    onSelect: (PlayerLookSection) -> Unit,
) {
    val haptic = LocalHapticController.current
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(sections, key = { it.name }) { item ->
            FilterChip(
                shape = partShape(CornerPart.BUTTON),
                selected = item == selected,
                onClick = {
                    if (item != selected) {
                        haptic.pillTabSwitch()
                        onSelect(item)
                    }
                },
                label = { Text(item.title) },
                leadingIcon = if (item == selected) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun LookBody(
    section: PlayerLookSection,
    vendor: Boolean,
    modifier: Modifier,
    editor: LookEditor,
    onOpenProgressStyles: () -> Unit,
    onJump: (PlayerLookSection) -> Unit,
) {
    val haptic = LocalHapticController.current
    val scroll = rememberScrollState()
    LaunchedEffect(section) { scroll.scrollTo(0) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp + LocalLookBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                section.title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    haptic.quickClick()
                    editor.commit { it.resetArea(section.area) }
                },
                enabled = !editor.look.sectionIsDefault(section.area),
                contentPadding = PaddingValues(horizontal = 0.dp),
                modifier = Modifier.semantics {
                    contentDescription = "Restore the ${section.title} section to its defaults"
                },
            ) {
                Text(stringResource(R.string.settings_reset_section), style = MaterialTheme.typography.labelLarge)
            }
        }
        val motion = InamiMotion.current
        AnimatedContent(
            targetState = section,
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            label = "lookSection",
        ) { open ->
            Column {
                if (vendor) {
                    VendorOptionsSection(editor, onOpenProgressStyles)
                } else {
                    PlayerLookSectionBody(open, editor, onOpenProgressStyles, onJump)
                }
            }
        }
    }
}

@Composable
internal fun PreviewFrame(
    look: PlayerLookSnapshot,
    settings: AppSettings,
    title: String,
    artist: String,
    artworkUri: String?,
    palette: ArtworkPalette?,
    playing: Boolean,
    outline: PlayerLookSection?,
    zoom: Boolean,
    onTarget: (PlayerLookSection) -> Unit,
    modifier: Modifier = Modifier,
    frameFallback: Boolean = false,
    highlight: PlayerPreviewTarget? = null,
    frameRing: Boolean = false,
    ringToken: Int = 0,
) {
    val frame = playerReferenceSize()
    val frameWidth = frame.width
    val frameHeight = frame.height
    var regions by remember { mutableStateOf<Map<PlayerPreviewTarget, Rect>>(emptyMap()) }
    var frameOrigin by remember { mutableStateOf(Offset.Zero) }
    // scaled report from the zoomed player cannot feed back into the scale itself.
    var frameRect by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current
    val motion = InamiMotion.current
    val frameWpx = with(density) { frameWidth.toPx() }
    val frameHpx = with(density) { frameHeight.toPx() }

    var regionFit by remember { mutableStateOf(0f) }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val fit = min(maxWidth.value / frameWidth.value, maxHeight.value / frameHeight.value)
        val part = outline?.target()?.let { regions[it] }
        val zoomed = zoom && part != null && regionFit > 0f && part!!.width > 0f && part!!.height > 0f
        val safeFit = if (regionFit > 0f) regionFit else fit
        val zoomScale = if (zoomed) {
            val contentW = part!!.width / safeFit
            val contentH = part!!.height / safeFit
            val scale = min(
                with(density) { maxWidth.toPx() } / contentW,
                with(density) { maxHeight.toPx() } / contentH,
            ) * ZoomFill
            if (safeFit > 0f && scale.isFinite() && scale > 0f) scale else fit
        } else {
            0f
        }
        val shiftX = if (zoomed) {
            zoomScale * (frameWpx / 2f - (part!!.center.x - frameRect.left) / safeFit)
        } else {
            0f
        }
        val shiftY = if (zoomed) {
            zoomScale * (frameHpx / 2f - (part!!.center.y - frameRect.top) / safeFit)
        } else {
            0f
        }
        // Smaller frames get smaller corners, or they cut into the buttons at the top and the bottom.
        val frameShape = RoundedCornerShape((minOf(frameWidth, frameHeight) * fit * FRAME_CORNER_SHARE).coerceAtMost(FrameCornerMax))
        Box(
            modifier = if (zoomed) {
                Modifier
                    .fillMaxSize()
                    .clip(cardShape(ZoomCorner))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            } else {
                Modifier
                    .requiredSize(frameWidth * fit, frameHeight * fit)
                    .onGloballyPositioned { coordinates ->
                        frameRect = coordinates.boundsInWindow()
                        regionFit = fit
                    }
                    .clip(frameShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(1.dp, MaterialTheme.colorScheme.outline, frameShape)
            },
            contentAlignment = Alignment.Center,
        ) {
            if (look.uiPreset == UiPreset.DEFAULT) {
                Box(
                    modifier = Modifier
                        .requiredSize(frameWidth, frameHeight)
                        .graphicsLayer {
                            scaleX = if (zoomed) zoomScale else fit
                            scaleY = scaleX
                            translationX = shiftX
                            translationY = shiftY
                        },
                ) {
                    PlayerLookPreviewHost(
                        look = look,
                        title = title,
                        artist = artist,
                        artworkUri = artworkUri,
                        palette = palette,
                        playing = playing,
                        onTarget = { target -> onTarget(target.toSection()) },
                        availableHeightDp = frameHeight.value,
                        landscape = frame.isLandscape,
                        onRegion = { target, rect ->
                            if (!zoomed && regions[target] != rect) regions = regions + (target to rect)
                        },
                        animationSpeed = settings.animationSpeed,
                        ambienceInPlayer = settings.ambience.showInPlayer,
                        progressBarStateStyles = settings.progressBarStateStyles,
                    )
                }
            } else {
                // The vendor stand-in is laid out at the same reference size as the real player, then scaled,
                // so its text never wraps or truncates inside a small preview.
                Box(
                    modifier = Modifier
                        .requiredSize(frameWidth, frameHeight)
                        .graphicsLayer {
                            scaleX = fit
                            scaleY = fit
                        },
                ) {
                    VendorPlayerPreview(
                        settings = settings.withPlayerLook(look),
                        songTitle = title,
                        songArtist = artist,
                        artworkUri = artworkUri,
                        palette = palette,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        val ringPad = with(density) { 4.dp.toPx() }
        val simpleRing = when {
            frameRing && frameRect.width > 0f -> {
                val room = with(density) { 3.dp.toPx() }
                Rect(
                    frameRect.left + room,
                    frameRect.top + room,
                    frameRect.right - room,
                    frameRect.bottom - room,
                )
            }
            highlight != null -> regions[highlight]?.takeIf { it.width > 0f && it.height > 0f }?.let { r ->
                Rect(
                    left = maxOf(r.left - ringPad, frameRect.left + ringPad),
                    top = maxOf(r.top - ringPad, frameRect.top + ringPad),
                    right = minOf(r.right + ringPad, frameRect.right - ringPad),
                    bottom = minOf(r.bottom + ringPad, frameRect.bottom - ringPad),
                )
            }
            else -> null
        }
        val ringCorner = with(density) { (if (frameRing) 30.dp else 14.dp).toPx() }
        val ringDraw = remember { Animatable(0f) }
        LaunchedEffect(ringToken, simpleRing != null) {
            if (simpleRing != null) {
                ringDraw.snapTo(0f)
                ringDraw.animateTo(1f, motion.spatial())
            } else {
                ringDraw.snapTo(0f)
            }
        }
        if (simpleRing != null) {
            val tint = MaterialTheme.colorScheme.primary
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .onGloballyPositioned { coordinates ->
                        frameOrigin = coordinates.boundsInWindow().topLeft
                    },
            ) {
                val grow = (1f - ringDraw.value) * with(density) { 12.dp.toPx() }
                val box = Rect(
                    simpleRing.left - grow,
                    simpleRing.top - grow,
                    simpleRing.right + grow,
                    simpleRing.bottom + grow,
                )
                drawRoundRect(
                    color = tint.copy(alpha = 0.06f * ringDraw.value),
                    topLeft = box.topLeft - frameOrigin,
                    size = box.size,
                    cornerRadius = CornerRadius(ringCorner),
                )
                drawRoundRect(
                    color = tint.copy(alpha = ringDraw.value),
                    topLeft = box.topLeft - frameOrigin,
                    size = box.size,
                    cornerRadius = CornerRadius(ringCorner),
                    style = Stroke(width = with(density) { 2.5.dp.toPx() }),
                )
            }
        }
        // sits just inside the phone edge instead of being clamped away at it.
        val edgeCover = outline == PlayerLookSection.COVER &&
            look.playerStyle.coverStyle == PlayerCoverStyle.FULL_BLEED &&
            frameRect.width > 0f && frameRect.height > 0f
        val edgeRing = if (edgeCover) {
            val room = with(LocalDensity.current) { 6.dp.toPx() }
            Rect(
                left = frameRect.left + room,
                top = frameRect.top + room,
                right = frameRect.right - room,
                bottom = frameRect.bottom - room,
            )
        } else {
            null
        }
        // empty, so the simple editor asks for a geometric fallback that always shows the cover area.
        val fallback = if (frameFallback && !zoomed &&
            frameRect.width > 0f && frameRect.height > 0f
        ) {
            val w = frameRect.width
            val h = frameRect.height
            fun band(from: Float, to: Float) = Rect(
                left = frameRect.left + w * 0.04f,
                top = frameRect.top + h * from,
                right = frameRect.right - w * 0.04f,
                bottom = frameRect.top + h * to,
            )
            when (outline) {
                PlayerLookSection.COVER -> if (look.playerStyle.coverStyle == PlayerCoverStyle.FULL_BLEED) {
                    band(0.01f, 0.99f)
                } else {
                    band(0.05f, 0.48f)
                }
                PlayerLookSection.TOP_BAR -> band(0.02f, 0.12f)
                PlayerLookSection.DETAILS -> band(0.56f, 0.75f)
                PlayerLookSection.PROGRESS -> band(0.74f, 0.82f)
                else -> null
            }
        } else {
            null
        }
        val outlined = if (simpleRing != null) {
            null
        } else {
            fallback ?: if (zoomed) null else outline?.target()?.let { regions[it] } ?: edgeRing
        }
        if (outlined != null) {
            val corner = with(LocalDensity.current) { 16.dp.toPx() }
            val stroke = with(LocalDensity.current) { 2.dp.toPx() }
            val inset = with(LocalDensity.current) { 4.dp.toPx() }
            val edge = with(LocalDensity.current) { 4.dp.toPx() }
            val half = with(LocalDensity.current) { HalfInset.toPx() }
            val detailBottom = with(LocalDensity.current) { DetailBottomInset.toPx() }
            val padded = if (outline == PlayerLookSection.DETAILS) {
                Rect(
                    left = outlined.left - half,
                    top = outlined.top + half,
                    right = outlined.right + half,
                    bottom = outlined.bottom - detailBottom,
                )
            } else {
                outlined.inflate(inset)
            }
            // The outline keeps its breathing room, but never grows past the frame it belongs to.
            val box = Rect(
                left = maxOf(padded.left, frameRect.left + stroke + edge),
                top = maxOf(padded.top, frameRect.top + stroke + edge),
                right = minOf(padded.right, frameRect.right - stroke - edge),
                bottom = minOf(padded.bottom, frameRect.bottom - stroke - edge),
            )
            val tint = MaterialTheme.colorScheme.primary
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .onGloballyPositioned { coordinates -> frameOrigin = coordinates.boundsInWindow().topLeft },
            ) {
                drawRoundRect(
                    color = tint.copy(alpha = 0.07f),
                    topLeft = box.topLeft - frameOrigin,
                    size = box.size,
                    cornerRadius = CornerRadius(corner),
                )
                drawRoundRect(
                    color = tint,
                    topLeft = box.topLeft - frameOrigin,
                    size = box.size,
                    cornerRadius = CornerRadius(corner),
                    style = Stroke(width = stroke),
                )
            }
        }
    }
}

private fun PlayerLookSection.target(): PlayerPreviewTarget? = when (this) {
    PlayerLookSection.TOP_BAR -> PlayerPreviewTarget.TOP_BAR
    PlayerLookSection.COVER -> PlayerPreviewTarget.COVER
    PlayerLookSection.DETAILS -> PlayerPreviewTarget.DETAILS
    PlayerLookSection.PROGRESS -> PlayerPreviewTarget.PROGRESS
    PlayerLookSection.CONTROLS -> PlayerPreviewTarget.CONTROLS
    PlayerLookSection.BOTTOM -> PlayerPreviewTarget.BOTTOM
    PlayerLookSection.ACTIONS, PlayerLookSection.OPTIONS -> null
}


private fun PlayerPreviewTarget.toSection(): PlayerLookSection = when (this) {
    PlayerPreviewTarget.TOP_BAR -> PlayerLookSection.TOP_BAR
    PlayerPreviewTarget.COVER -> PlayerLookSection.COVER
    PlayerPreviewTarget.DETAILS -> PlayerLookSection.DETAILS
    PlayerPreviewTarget.PROGRESS -> PlayerLookSection.PROGRESS
    PlayerPreviewTarget.CONTROLS -> PlayerLookSection.CONTROLS
    PlayerPreviewTarget.BOTTOM -> PlayerLookSection.BOTTOM
    PlayerPreviewTarget.ACTIONS -> PlayerLookSection.ACTIONS
    else -> PlayerLookSection.OPTIONS
}
