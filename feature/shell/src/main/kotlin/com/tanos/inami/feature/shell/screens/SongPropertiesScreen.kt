package com.tanos.inami.feature.shell.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MusicOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.feature.library.lastfm.LastFmTrackCard
import com.tanos.inami.feature.shell.storage.rememberFileWriteAccessLauncher
import com.tanos.inami.model.CornerPart
import kotlinx.coroutines.launch

internal val PropertiesCoverShape: Shape
    @Composable get() = partShape(CornerPart.PAGE_COVER, 48.dp)
internal val PropertiesCoverSize = 224.dp

@Composable
fun SongPropertiesScreen(
    songId: Long?,
    onlineTitle: String? = null,
    onlineArtist: String? = null,
    onlineArtworkUrl: String? = null,
    onlineSourceUrl: String? = null,
    onlineDurationMs: Long = 0L,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    onEditLyrics: () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: SongPropertiesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(songId, onlineSourceUrl) {
        when {
            songId != null -> viewModel.loadLocal(songId)
            onlineSourceUrl != null -> viewModel.loadOnline(
                title = onlineTitle.orEmpty(),
                artist = onlineArtist,
                artworkUrl = onlineArtworkUrl,
                sourceUrl = onlineSourceUrl,
                durationMs = onlineDurationMs,
            )
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val text = when (event) {
                is SongPropertiesEvent.Message -> event.text
                is SongPropertiesEvent.Saved -> {
                    haptic.successPulse()
                    event.text
                }
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            scope.launch { snackbarHostState.showSnackbar(text) }
        }
    }

    val editor = state.editor
    val lastEditor = remember { mutableStateOf<SongTagEditorState?>(null) }
    SideEffect { if (editor != null) lastEditor.value = editor }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val leaveEditing = {
        if (editor?.hasChanges == true) {
            confirmDiscard = true
        } else {
            haptic.sectionClose()
            viewModel.cancelEditing()
        }
    }
    BackHandler(enabled = editor != null) { if (editor?.saving == false) leaveEditing() }

    val askForWriteAccess = rememberFileWriteAccessLauncher(viewModel::onStorageAccessResult)
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.pickCover(uri)
    }
    LaunchedEffect(state.storageAccess) {
        val request = state.storageAccess ?: return@LaunchedEffect
        viewModel.storageAccessLaunched()
        askForWriteAccess(request)
    }

    val bottomInset = maxOf(
        contentPadding.calculateBottomPadding(),
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    )

    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = if (editor != null) "Edit tags" else "Song properties",
                onNavigateUp = if (editor != null) {
                    { if (!editor.saving) leaveEditing() }
                } else {
                    onNavigateUp
                },
                navigationIcon = if (editor != null) Icons.Filled.Close else Icons.AutoMirrored.Filled.ArrowBack,
                actions = {
                    AnimatedVisibility(
                        visible = editor == null && state.canEdit && songId != null,
                        enter = scaleIn(motion.fastSpatial()) + fadeIn(motion.fastEffects()),
                        exit = scaleOut(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
                    ) {
                        InamiTooltip("Edit tags") {
                            IconButton(
                                onClick = {
                                    haptic.sectionOpen()
                                    viewModel.startEditing()
                                },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit tags")
                            }
                        }
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(
                snackbarHostState,
                modifier = Modifier.padding(bottom = if (editor != null) EditorToolbarClearance else bottomInset),
            )
        },
        contentWindowInsets = WindowInsets(0.dp),
    ) { innerPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
        ) {
            AnimatedContent(
                targetState = editor != null,
                transitionSpec = {
                    (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.96f))
                        .togetherWith(fadeOut(motion.fastEffects()))
                },
                label = "propertiesMode",
            ) { editing ->
                val shownEditor = editor ?: lastEditor.value
                if (editing && shownEditor != null) {
                    SongTagEditorContent(
                        editor = shownEditor,
                        canChangeCover = state.canChangeCover,
                        bottomPadding = bottomInset + EditorToolbarClearance,
                        onFieldChange = viewModel::updateField,
                        onRevertField = viewModel::revertField,
                        onPickCover = {
                            coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onResetCover = viewModel::resetCover,
                        onUseSuggestedCover = viewModel::useSuggestedCover,
                        onEmbedLyricsChange = viewModel::setEmbedLyrics,
                    )
                } else {
                    SongPropertiesContent(
                        state = state,
                        bottomPadding = bottomInset + 24.dp,
                        onEdit = {
                            haptic.sectionOpen()
                            viewModel.startEditing()
                        },
                        onEnrich = {
                            haptic.quickClick()
                            viewModel.startEditing(enrichNow = true)
                        },
                        onEditLyrics = {
                            haptic.sectionOpen()
                            onEditLyrics()
                        },
                        onCopy = { label, value ->
                            haptic.quickClick()
                            copyToClipboard(context, label, value)
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar("$label copied")
                            }
                        },
                    )
                }
            }
            AnimatedVisibility(
                visible = editor != null,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(motion.spatial()) { it } + fadeIn(motion.effects()),
                exit = slideOutVertically(motion.fastSpatial()) { it } + fadeOut(motion.fastEffects()),
            ) {
                val shownEditor = editor ?: lastEditor.value
                if (shownEditor != null) {
                    SongTagEditorToolbar(
                        editor = shownEditor,
                        bottomInset = bottomInset,
                        onRevertAll = {
                            haptic.quickClick()
                            viewModel.revertAll()
                        },
                        onEnrich = {
                            haptic.quickClick()
                            viewModel.enrich()
                        },
                        onStopEnriching = {
                            haptic.quickClick()
                            viewModel.stopEnriching()
                        },
                        onSave = {
                            haptic.quickClick()
                            viewModel.save()
                        },
                    )
                }
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = {
                Text(
                    if (editor?.lookup != null) {
                        "Your edits and what Inami found won't be saved."
                    } else {
                        "Your edits won't be saved."
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDiscard = false
                        haptic.sectionClose()
                        viewModel.cancelEditing()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }, shapes = ButtonDefaults.shapes()) {
                    Text("Keep editing")
                }
            },
        )
    }
}

@Composable
private fun SongPropertiesContent(
    state: SongPropertiesState,
    bottomPadding: Dp,
    onEdit: () -> Unit,
    onEnrich: () -> Unit,
    onEditLyrics: () -> Unit,
    onCopy: (label: String, value: String) -> Unit,
) {
    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        state.notFound -> MissingSong()
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
        ) {
            item(key = "hero") {
                PropertiesHero(state = state, onEdit = onEdit, onEnrich = onEnrich)
            }
            state.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                item(key = "lastfm-track") {
                    LastFmTrackCard(
                        artist = artist,
                        title = state.title,
                        inset = 0.dp,
                        modifier = Modifier.padding(top = 20.dp),
                    )
                }
            }
            state.lyrics?.let { kind ->
                item(key = "lyrics_header") { SegmentedListHeader("Lyrics") }
                item(key = "lyrics") { LyricsRow(kind, state.lyricsEdited, onEditLyrics) }
            }
            state.sections.forEach { section -> propertySection(section, onCopy) }
            if (state.fetching) {
                item(key = "fetching") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LoadingIndicator(Modifier.size(32.dp))
                        Text(
                            "Looking up this song…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            enrichedSection(state.enrichedEntries)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PropertiesHero(state: SongPropertiesState, onEdit: () -> Unit, onEnrich: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtworkImage(
            model = state.artworkModel,
            contentDescription = null,
            modifier = Modifier.size(PropertiesCoverSize),
            shape = PropertiesCoverShape,
        )
        Spacer(Modifier.size(20.dp))
        Text(
            state.title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        state.artist?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        state.album?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (state.highlights.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.highlights.forEach { HighlightChip(it) }
            }
        }
        if (state.canEdit) {
            Row(
                modifier = Modifier.padding(top = 20.dp).widthIn(max = 420.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onEdit,
                    modifier = Modifier.weight(1f).heightIn(min = ButtonDefaults.MediumContainerHeight),
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                    Spacer(Modifier.size(ButtonDefaults.MediumIconSpacing))
                    Text("Edit", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
                }
                Button(
                    onClick = onEnrich,
                    modifier = Modifier.weight(1f).heightIn(min = ButtonDefaults.MediumContainerHeight),
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                    Spacer(Modifier.size(ButtonDefaults.MediumIconSpacing))
                    Text("Enrich", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
                }
            }
        }
    }
}

@Composable
private fun HighlightChip(text: String) {
    Surface(
        shape = badgeShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun LyricsRow(kind: SongLyricsKind, edited: Boolean, onEdit: () -> Unit) {
    SegmentedListItem(
        index = 0,
        count = 1,
        onClick = onEdit,
        onClickLabel = if (kind == SongLyricsKind.NONE) "Write lyrics" else "Edit lyrics",
    ) {
        Icon(Icons.Outlined.Lyrics, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(
                if (kind == SongLyricsKind.NONE) "Add lyrics" else "Edit lyrics",
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            Text(
                if (edited) "${kind.label} \u00B7 Your version" else kind.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun LazyListScope.propertySection(section: PropertySection, onCopy: (String, String) -> Unit) {
    item(key = "section_${section.title}") { SegmentedListHeader(section.title) }
    section.entries.forEachIndexed { index, entry ->
        item(key = "section_${section.title}_${entry.label}") {
            SegmentedListItem(
                index = index,
                count = section.entries.size,
                onClick = if (entry.copyable) {
                    { onCopy(entry.label, entry.value) }
                } else {
                    null
                },
                onClickLabel = if (entry.copyable) "Copy ${entry.label.lowercase()}" else null,
            ) {
                Text(
                    entry.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    entry.value,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.End,
                    maxLines = if (entry.copyable) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (entry.copyable) {
                    Icon(
                        Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.enrichedSection(entries: List<EnrichedEntry>) {
    if (entries.isEmpty()) return
    item(key = "enriched_header") { SegmentedListHeader("Found by Inami") }
    entries.forEachIndexed { index, entry ->
        item(key = "enriched_${entry.label}") {
            SegmentedListItem(index = index, count = entries.size) {
                Text(
                    entry.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End,
                ) {
                    if (entry.before.isNotBlank() && entry.before != entry.after) {
                        Text(
                            entry.before,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textDecoration = TextDecoration.LineThrough,
                            textAlign = TextAlign.End,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        entry.after,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.End,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MissingSong() {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = MaterialShapes.Cookie9Sided.toShape(),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {}
            Icon(
                Icons.Outlined.MusicOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(40.dp),
            )
        }
        Text(
            "Song not found",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            "It may have been removed from your library.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun copyToClipboard(context: android.content.Context, label: String, value: String) {
    val manager = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    manager.setPrimaryClip(android.content.ClipData.newPlainText(label, value))
}
