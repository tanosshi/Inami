package com.tanos.inami.feature.shell.settings

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.feature.player.PlayerLookPreviewHost
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.SavedPlayerLook
import com.tanos.inami.model.UiPreset
import kotlin.math.min
import kotlinx.coroutines.launch

/** Shared with the preset thumbnails, so a thumbnail and the band show the same player, only smaller. */
internal val PreviewFrameShape = RoundedCornerShape(32.dp)
private val PreviewFloor = 320.dp

private val CompactBreakpoint = 600.dp
private val ExpandedBreakpoint = 840.dp
private val FixedPanelWidth = 360.dp

@Composable
internal fun PlayerLookScreen(
    settings: AppSettings,
    look: PlayerLookSnapshot,
    active: ActiveLook,
    canUndo: Boolean,
    edited: Boolean,
    presets: List<PlayerLookPreset>,
    savedLooks: List<SavedPlayerLook>,
    customLook: PlayerLookSnapshot?,
    songTitle: String,
    songArtist: String,
    artworkUri: String?,
    palette: ArtworkPalette?,
    onEdit: ((PlayerLookSnapshot) -> PlayerLookSnapshot) -> Unit,
    onUndo: () -> Unit,
    onRevert: () -> Unit,
    onApplyPreset: (PlayerLookPreset) -> Unit,
    onApplySaved: (SavedPlayerLook) -> Unit,
    onApplyCustom: (PlayerLookSnapshot) -> Unit,
    onSaveCurrent: (String) -> Unit,
    onRenameSaved: (String, String) -> Unit,
    onDeleteSaved: (String) -> Unit,
    onOpenProgressStyles: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val vendor = look.uiPreset != UiPreset.DEFAULT
    val sections = if (vendor) listOf(PlayerLookSection.OPTIONS) else PlayerLookSection.playerSections
    var section by rememberSaveable { mutableStateOf(PlayerLookSection.COVER) }
    var open by rememberSaveable { mutableStateOf(false) }
    var playing by rememberSaveable { mutableStateOf(true) }
    var gallery by rememberSaveable { mutableStateOf(false) }
    var savePrompt by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<SavedPlayerLook?>(null) }
    var deleting by remember { mutableStateOf<SavedPlayerLook?>(null) }
    var draft by remember { mutableStateOf<PlayerLookSnapshot?>(null) }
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
            section = PlayerLookSection.COVER
        }
    }

    fun select(next: PlayerLookSection) {
        if (next != section) {
            haptic.quickClick()
            section = next
        }
        if (!open) open = true
    }

    val header: @Composable () -> Unit = {
        LookHeader(
            active = active,
            edited = edited,
            canUndo = canUndo,
            onUndo = { haptic.quickClick(); onUndo() },
            onRevert = { haptic.quickClick(); onRevert() },
            playing = playing,
            onTogglePlaying = { haptic.quickClick(); playing = !playing },
            onOpenGallery = { haptic.quickClick(); gallery = true },
            onSave = { haptic.quickClick(); savePrompt = true },
        )
    }

    val layoutChoice: @Composable () -> Unit = {
        LookLayoutChoice(
            controlStyle = look.playerStyle.controlStyle,
            onSelect = { style ->
                haptic.pillTabSwitch()
                onEdit {
                    it.copy(uiPreset = UiPreset.DEFAULT, playerStyle = it.playerStyle.copy(controlStyle = style))
                }
            },
        )
    }

    /** [chrome] draws the layout and section choosers at the top of the pane, which is where they belong. */
    val body: @Composable (Boolean, Modifier) -> Unit = { chrome, bodyModifier ->
        LookBody(
            section = section,
            vendor = vendor,
            sections = sections,
            modifier = bodyModifier,
            editor = editor,
            onOpenProgressStyles = onOpenProgressStyles,
            onJump = ::select,
            chrome = chrome,
            layoutChoice = layoutChoice,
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
                    PreviewFrame(
                        look = previewLook,
                        settings = settings,
                        title = songTitle,
                        artist = songArtist,
                        artworkUri = artworkUri,
                        palette = palette,
                        playing = playing,
                        onTarget = ::select,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
                Surface(
                    modifier = if (expanded) {
                        Modifier.width(FixedPanelWidth).fillMaxHeight()
                    } else {
                        Modifier.weight(1f).fillMaxHeight()
                    },
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column {
                        header()
                        body(false, Modifier.weight(1f))
                    }
                }
            }
        } else {
            val openHeight = (maxHeight - PreviewFloor - 96.dp).coerceIn(260.dp, 380.dp)
            Column(Modifier.fillMaxSize()) {
                PreviewFrame(
                    look = previewLook,
                    settings = settings,
                    title = songTitle,
                    artist = songArtist,
                    artworkUri = artworkUri,
                    palette = palette,
                    playing = playing,
                    onTarget = ::select,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .heightIn(min = PreviewFloor)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
                PlayerLookControlsSheet(
                    stop = if (open) LookSheetStop.OPEN else LookSheetStop.PEEK,
                    openHeight = openHeight,
                    onStopChange = { open = it == LookSheetStop.OPEN },
                    header = header,
                    body = { bodyModifier -> body(true, bodyModifier) },
                )
            }
        }
    }

    if (gallery) {
        PlayerLookGallerySheet(
            active = active,
            savedLooks = savedLooks,
            presets = presets,
            customLook = customLook,
            onDismiss = { gallery = false },
            onSaveCurrent = {
                gallery = false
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
            onShareSaved = { saved -> scope.launch { shareSavedPlayerLook(context, saved) } },
            onDeleteSaved = { deleting = it },
        )
    }
    if (savePrompt) {
        LookNameDialog(
            title = "Save as a preset",
            intro = "It joins the presets, ready to come back to at any time.",
            icon = Icons.Rounded.BookmarkAdd,
            initial = if (active.isCustom) "My look" else active.name(),
            takenNames = savedLooks.map { it.name },
            replaceAllowed = true,
            confirmLabel = "Save",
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
            title = "Rename preset",
            intro = "Only the name changes; the look stays as saved.",
            icon = Icons.Rounded.Edit,
            initial = saved.name,
            takenNames = savedLooks.filter { it.id != saved.id }.map { it.name },
            replaceAllowed = false,
            confirmLabel = "Rename",
            onConfirm = { name ->
                onRenameSaved(saved.id, name)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { saved ->
        ConfirmLookDialog(
            title = "Delete “${saved.name}”?",
            text = if (active.saved?.id == saved.id) {
                "The preset is removed. The player keeps this look until you change it. This can't be undone."
            } else {
                "The preset is removed from your presets. This can't be undone."
            },
            confirm = "Delete",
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

@Composable
private fun LookHeader(
    active: ActiveLook,
    edited: Boolean,
    canUndo: Boolean,
    playing: Boolean,
    onUndo: () -> Unit,
    onRevert: () -> Unit,
    onTogglePlaying: () -> Unit,
    onOpenGallery: () -> Unit,
    onSave: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    active.name(),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (edited) "Edited" else "Applied",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (edited) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (canUndo) {
                FilledTonalIconButton(onClick = onUndo) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo last change", modifier = Modifier.size(20.dp))
                }
            }
            if (edited) {
                FilledTonalIconButton(onClick = onRevert) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = "Revert the edits", modifier = Modifier.size(20.dp))
                }
            }
            FilledTonalIconButton(onClick = onTogglePlaying) {
                Icon(
                    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (playing) "Show the paused player" else "Show the playing player",
                    modifier = Modifier.size(20.dp),
                )
            }
            FilledTonalIconButton(onClick = onOpenGallery) {
                Icon(Icons.Rounded.Bookmarks, contentDescription = "Presets", modifier = Modifier.size(20.dp))
            }
            FilledTonalIconButton(onClick = onSave) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save current look", modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** The three layouts with the one line that says what each one draws. */
@Composable
private fun LookLayoutChoice(controlStyle: PlayerControlStyle, onSelect: (PlayerControlStyle) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
        Text(
            "Layout",
            style = MaterialTheme.typography.titleSmallEmphasized,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        InamiConnectedChoiceGroup(
            options = PlayerControlStyle.entries,
            selected = controlStyle,
            onSelect = onSelect,
            label = {
                when (it) {
                    PlayerControlStyle.MATERIAL -> "Material"
                    PlayerControlStyle.GLASS -> "Poster"
                    PlayerControlStyle.PLAIN -> "Desktop"
                }
            },
            modifier = Modifier.padding(horizontal = 0.dp),
        )
        Text(
            controlStyle.description(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

/** Connected button group of the parts of the player; one row, 2dp apart, never wraps. */
@Composable
private fun LookSectionGroup(
    sections: List<PlayerLookSection>,
    selected: PlayerLookSection,
    onSelect: (PlayerLookSection) -> Unit,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        sections.forEachIndexed { index, section ->
            ToggleButton(
                checked = section == selected,
                onCheckedChange = {
                    if (section != selected) {
                        haptic.pillTabSwitch()
                        onSelect(section)
                    }
                },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    sections.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier.weight(1f).height(48.dp),
                contentPadding = PaddingValues(horizontal = 0.dp),
            ) {
                Icon(section.icon, contentDescription = section.title, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun LookBody(
    section: PlayerLookSection,
    vendor: Boolean,
    sections: List<PlayerLookSection>,
    modifier: Modifier,
    editor: LookEditor,
    onOpenProgressStyles: () -> Unit,
    onJump: (PlayerLookSection) -> Unit,
    chrome: Boolean,
    layoutChoice: @Composable () -> Unit,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(section) { scroll.scrollTo(0) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (chrome) {
            layoutChoice()
            if (vendor) {
                Text(
                    PlayerLookSection.OPTIONS.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            } else {
                LookSectionGroup(sections, section, onJump)
            }
        }
        Text(
            section.hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (vendor) {
            VendorOptionsSection(editor, onOpenProgressStyles)
        } else {
            PlayerLookSectionBody(section, editor, onOpenProgressStyles, onJump)
        }
    }
}

/**
 * The real player, composed at the device's own dp size and scaled into the room it is given, so it takes the
 * same layout branch as the player itself. The whole player always stays in view, and tapping a control in it
 * picks the section that control belongs to.
 */
@Composable
private fun PreviewFrame(
    look: PlayerLookSnapshot,
    settings: AppSettings,
    title: String,
    artist: String,
    artworkUri: String?,
    palette: ArtworkPalette?,
    playing: Boolean,
    onTarget: (PlayerLookSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val frameWidth = configuration.screenWidthDp.dp
    val frameHeight = configuration.screenHeightDp.dp

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val fit = min(maxWidth.value / frameWidth.value, maxHeight.value / frameHeight.value)
        Box(
            modifier = Modifier
                .requiredSize(frameWidth * fit, frameHeight * fit)
                .clip(PreviewFrameShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            if (look.uiPreset == UiPreset.DEFAULT) {
                Box(
                    modifier = Modifier
                        .requiredSize(frameWidth, frameHeight)
                        .scale(fit),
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
                        landscape = landscape,
                    )
                }
            } else {
                VendorPlayerPreview(
                    settings = settings,
                    songTitle = title,
                    songArtist = artist,
                    artworkUri = artworkUri,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

private fun PlayerPreviewTarget.toSection(): PlayerLookSection = when (this) {
    PlayerPreviewTarget.TOP_BAR -> PlayerLookSection.TOP_BAR
    PlayerPreviewTarget.COVER -> PlayerLookSection.COVER
    PlayerPreviewTarget.DETAILS -> PlayerLookSection.DETAILS
    PlayerPreviewTarget.PROGRESS -> PlayerLookSection.PROGRESS
    PlayerPreviewTarget.CONTROLS -> PlayerLookSection.CONTROLS
    PlayerPreviewTarget.ACTIONS -> PlayerLookSection.ACTIONS
}
