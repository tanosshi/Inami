package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.PreviewSong
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ExpressiveStyle
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.SavedPlayerLook
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.resetArea
import com.tanos.inami.model.sectionIsDefault
import kotlinx.coroutines.launch

private val CompactBreakpoint = 600.dp
private val ExpandedBreakpoint = 840.dp
private val FixedPanelWidth = 360.dp
private val HalfSheetFraction = 0.42f
private val FullStripFraction = 0.25f
private val PreviewReserve = 160.dp
private val ZoomedPreviewReserve = 96.dp
private val SheetFloor = 132.dp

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
    song: PreviewSong?,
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
    val expressive = look.playerStyle.isExpressive
    val sections = if (vendor) listOf(PlayerLookSection.OPTIONS) else PlayerLookSection.playerSections(expressive)
    var section by rememberSaveable { mutableStateOf(if (expressive) PlayerLookSection.LAYOUT else PlayerLookSection.TOP_BAR) }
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

    LaunchedEffect(sections) {
        if (section !in sections) section = sections.first()
    }

    fun select(next: PlayerLookSection) {
        if (next != section) {
            haptic.pillTabSwitch()
            section = next
        }
        if (stop == LookSheetStop.PEEK) stop = LookSheetStop.HALF
    }

    val longName = song?.let { stringResource(R.string.settings_extended_nightcore_remix_deluxe_edition, it.title) }
    val previewSong = remember(song, longTitle, noArtwork, longName) {
        song?.copy(
            title = if (longTitle && longName != null) longName else song.title,
            artworkUri = if (noArtwork) null else song.artworkUri,
        )
    }
    val shownLook = if (comparing && baseline != null) baseline else previewLook
    val hostLook = if (lyrics) shownLook.copy(playerAlwaysShowLyrics = true) else shownLook

    val header: @Composable () -> Unit = {
        Column {
            LookHeader(
                active = active,
                edited = edited,
                tapHint = !vendor && stop == LookSheetStop.PEEK,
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
            if (sections.size > 1) LookSectionTabs(sections = sections, selected = section, onSelect = ::select)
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
        Box(previewModifier) {
            if (previewSong != null) {
                PreviewFrame(
                    look = hostLook,
                    settings = settings,
                    song = previewSong,
                    playing = playing,
                    outline = if (comparing) null else section,
                    zoom = stop == LookSheetStop.FULL,
                    onTarget = ::select,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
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
                    Column(Modifier.padding(top = 12.dp)) {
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
            song = song ?: PreviewSong.Fallback,
            controlStyle = look.playerStyle.controlStyle.takeUnless { expressive || vendor },
            onSelectLayout = { style ->
                haptic.pillTabSwitch()
                onEdit {
                    it.copy(uiPreset = UiPreset.DEFAULT, playerStyle = it.playerStyle.copy(controlStyle = style, expressive = ExpressiveStyle()))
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

internal val HalfInset = 3.dp
internal val DetailBottomInset = 6.5.dp

@Composable
private fun LookBody(
    section: PlayerLookSection,
    vendor: Boolean,
    modifier: Modifier,
    editor: LookEditor,
    onOpenProgressStyles: () -> Unit,
    onJump: (PlayerLookSection) -> Unit,
) {
    val motion = InamiMotion.current
    val pages = rememberSaveableStateHolder()
    AnimatedContent(
        targetState = section,
        transitionSpec = {
            val direction = if (targetState.tabOrder > initialState.tabOrder) 1 else -1
            val enter = slideInHorizontally(motion.spatial<IntOffset>()) { width -> direction * width / 5 } + fadeIn(motion.effects())
            val exit = slideOutHorizontally(motion.fastSpatial<IntOffset>()) { width -> -direction * width / 5 } + fadeOut(motion.fastEffects())
            // The sheet animates its own height.
            enter togetherWith exit using null
        },
        label = "lookSection",
        modifier = modifier.fillMaxWidth(),
    ) { open ->
        // Every section keeps its own scroll position while the editor is open.
        pages.SaveableStateProvider(open.name) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp + LocalLookBottomInset.current),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionTitle(open, editor)
                if (vendor) {
                    VendorOptionsSection(editor, onOpenProgressStyles)
                } else {
                    PlayerLookSectionBody(open, editor, onOpenProgressStyles, onJump)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SectionTitle(section: PlayerLookSection, editor: LookEditor) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(section.title, style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                section.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(
            visible = !editor.look.sectionIsDefault(section.area),
            enter = scaleIn(motion.fastSpatial(), initialScale = 0.8f) + fadeIn(motion.effects()),
            exit = scaleOut(motion.fastSpatial(), targetScale = 0.8f) + fadeOut(motion.fastEffects()),
        ) {
            FilledTonalButton(
                onClick = {
                    haptic.quickClick()
                    editor.commit { it.resetArea(section.area) }
                },
                shapes = buttonShapesFor(40.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.padding(start = 12.dp).semantics {
                    contentDescription = "Restore the ${section.title} section to its defaults"
                },
            ) {
                Text(stringResource(R.string.settings_reset), maxLines = 1, softWrap = false)
            }
        }
    }
}

internal fun PlayerPreviewTarget.toSection(): PlayerLookSection = when (this) {
    PlayerPreviewTarget.TOP_BAR -> PlayerLookSection.TOP_BAR
    PlayerPreviewTarget.COVER -> PlayerLookSection.COVER
    PlayerPreviewTarget.DETAILS -> PlayerLookSection.DETAILS
    PlayerPreviewTarget.PROGRESS -> PlayerLookSection.PROGRESS
    PlayerPreviewTarget.CONTROLS -> PlayerLookSection.CONTROLS
    PlayerPreviewTarget.BOTTOM -> PlayerLookSection.BOTTOM
    PlayerPreviewTarget.ACTIONS -> PlayerLookSection.ACTIONS
    else -> PlayerLookSection.OPTIONS
}
