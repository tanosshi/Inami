package com.tanos.inami.feature.shell.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.theme.cardShapes

/** Room the floating toolbar takes above the bottom inset, so the last field and snackbars stay clear. */
internal val EditorToolbarClearance = 104.dp

@Composable
internal fun SongTagEditorContent(
    editor: SongTagEditorState,
    canChangeCover: Boolean,
    bottomPadding: Dp,
    onFieldChange: (SongTagField, String) -> Unit,
    onRevertField: (SongTagField) -> Unit,
    onPickCover: () -> Unit,
    onResetCover: () -> Unit,
    onUseSuggestedCover: () -> Unit,
    onEmbedLyricsChange: (Boolean) -> Unit,
) {
    val fieldsEnabled = !editor.saving
    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
    ) {
        item(key = "cover") {
            CoverEditor(
                editor = editor,
                canChangeCover = canChangeCover && fieldsEnabled,
                onPickCover = onPickCover,
                onResetCover = onResetCover,
                onUseSuggestedCover = onUseSuggestedCover,
            )
        }
        item(key = "enrich-status") { EnrichStatus(editor) }
        item(key = "song-header") { SegmentedListHeader("Song") }
        item(key = "song-fields") {
            FieldGroup {
                TagTextField(SongTagField.Title, editor, fieldsEnabled, onFieldChange, onRevertField)
                TagTextField(SongTagField.Artist, editor, fieldsEnabled, onFieldChange, onRevertField)
            }
        }
        item(key = "album-header") { SegmentedListHeader("Album") }
        item(key = "album-fields") {
            FieldGroup {
                TagTextField(SongTagField.Album, editor, fieldsEnabled, onFieldChange, onRevertField)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TagTextField(
                        SongTagField.TrackNumber, editor, fieldsEnabled, onFieldChange, onRevertField,
                        modifier = Modifier.weight(1f),
                    )
                    TagTextField(
                        SongTagField.Year, editor, fieldsEnabled, onFieldChange, onRevertField,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        item(key = "genre-header") { SegmentedListHeader("Genre") }
        item(key = "genre-fields") {
            FieldGroup {
                TagTextField(SongTagField.Genre, editor, fieldsEnabled, onFieldChange, onRevertField, last = true)
            }
        }
        editor.fetchedLyrics?.let { lyrics ->
            item(key = "lyrics-header") { SegmentedListHeader("Lyrics") }
            item(key = "lyrics") {
                LyricsToggle(
                    lyrics = lyrics,
                    intoFile = editor.fileBacked,
                    embed = editor.embedLyrics,
                    enabled = fieldsEnabled,
                    onEmbedChange = onEmbedLyricsChange,
                )
            }
        }
        if (editor.foundMore.isNotEmpty()) {
            item(key = "more-header") { SegmentedListHeader("Also found") }
            itemsIndexed(editor.foundMore, key = { _, info -> "more-${info.name}" }) { index, info ->
                FoundInfoRow(info, index, editor.foundMore.size)
            }
        }
        item(key = "footnote") {
            Text(
                if (canChangeCover) {
                    "Saving writes these tags into the file and updates your library."
                } else {
                    "This song has no file, so changes are saved in your library only."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp, start = 16.dp, end = 16.dp),
            )
        }
    }
}

@Composable
private fun CoverEditor(
    editor: SongTagEditorState,
    canChangeCover: Boolean,
    onPickCover: () -> Unit,
    onResetCover: () -> Unit,
    onUseSuggestedCover: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(PropertiesCoverSize)) {
            AnimatedContent(
                targetState = editor.coverModel,
                transitionSpec = { fadeIn(motion.effects()).togetherWith(fadeOut(motion.fastEffects())) },
                label = "editorCover",
            ) { model ->
                ArtworkImage(
                    model = model,
                    contentDescription = if (editor.pendingCover != null) "New cover" else "Current cover",
                    modifier = Modifier.fillMaxSize(),
                    shape = PropertiesCoverShape,
                )
            }
            if (editor.preparingCover) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = PropertiesCoverShape,
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f),
                ) {
                    Box(contentAlignment = Alignment.Center) { LoadingIndicator() }
                }
            }
            if (canChangeCover) {
                FilledIconButton(
                    onClick = {
                        haptic.quickClick()
                        onPickCover()
                    },
                    enabled = !editor.preparingCover,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(IconButtonDefaults.mediumContainerSize()),
                ) {
                    Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = "Choose a cover")
                }
            }
        }
        val hasCoverChoice = editor.pendingCover != null || editor.suggestedCover != null
        val coverChoice = rememberLastShown(editor.takeIf { hasCoverChoice }) ?: editor
        AnimatedVisibility(
            visible = hasCoverChoice,
            enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
            exit = shrinkVertically(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
        ) {
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (coverChoice.suggestedCover != null) {
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            onUseSuggestedCover()
                        },
                        enabled = canChangeCover,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Use found cover")
                    }
                }
                if (coverChoice.pendingCover != null) {
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            onResetCover()
                        },
                        enabled = canChangeCover,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Keep current cover")
                    }
                }
            }
        }
    }
}

@Composable
private fun EnrichStatus(editor: SongTagEditorState) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = editor.enriching,
        enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
        exit = shrinkVertically(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
            shape = cardShapes.extraLarge,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LoadingIndicator(
                    modifier = Modifier.size(40.dp),
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Column(Modifier.weight(1f)) {
                    Text("Enriching", style = MaterialTheme.typography.titleSmall)
                    AnimatedContent(
                        targetState = editor.enrichStep.orEmpty(),
                        transitionSpec = { fadeIn(motion.fastEffects()).togetherWith(fadeOut(motion.fastEffects())) },
                        label = "enrichStep",
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    ) { step ->
                        Text(
                            step,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FieldGroup(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = cardShapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) { content() }
    }
}

@Composable
private fun TagTextField(
    field: SongTagField,
    editor: SongTagEditorState,
    enabled: Boolean,
    onChange: (SongTagField, String) -> Unit,
    onRevert: (SongTagField) -> Unit,
    modifier: Modifier = Modifier,
    last: Boolean = false,
) {
    val haptic = LocalHapticController.current
    val error = when (field) {
        SongTagField.Title -> editor.titleError
        SongTagField.Year -> editor.yearError
        SongTagField.TrackNumber -> editor.trackError
        else -> false
    }
    val numeric = field == SongTagField.Year || field == SongTagField.TrackNumber
    val enriched = field in editor.enrichedFields
    OutlinedTextField(
        value = editor.draft[field],
        onValueChange = { onChange(field, it) },
        label = { Text(field.label) },
        enabled = enabled,
        singleLine = true,
        isError = error,
        shape = cardShapes.large,
        modifier = modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(
            capitalization = if (numeric) KeyboardCapitalization.None else KeyboardCapitalization.Words,
            keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
            imeAction = if (last) ImeAction.Done else ImeAction.Next,
        ),
        trailingIcon = if (editor.isChanged(field)) {
            {
                InamiTooltip("Undo ${field.label.lowercase()} change") {
                    IconButton(
                        onClick = {
                            haptic.quickClick()
                            onRevert(field)
                        },
                        enabled = enabled,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo ${field.label.lowercase()} change")
                    }
                }
            }
        } else {
            null
        },
        supportingText = when {
            error -> {
                { Text(fieldError(field)) }
            }
            enriched -> {
                {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                        Spacer(Modifier.size(4.dp))
                        Text("Found by Inami", color = MaterialTheme.colorScheme.tertiary)
                    }
                }
            }
            field == SongTagField.Genre -> {
                { Text("Separate several with commas") }
            }
            else -> null
        },
    )
}

private fun fieldError(field: SongTagField): String = when (field) {
    SongTagField.Title -> "A title is required"
    SongTagField.Year -> "Use four digits, like 2024"
    SongTagField.TrackNumber -> "Track numbers start at 1"
    else -> ""
}

@Composable
private fun FoundInfoRow(info: FoundInfo, index: Int, count: Int) {
    SegmentedListItem(index = index, count = count) {
        Icon(
            when (info) {
                FoundInfo.Cover -> Icons.Outlined.Album
                FoundInfo.ArtistPicture -> Icons.Outlined.AccountCircle
                FoundInfo.Comments -> Icons.Outlined.Forum
            },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
        )
        Column(Modifier.weight(1f)) {
            Text(info.label, style = MaterialTheme.typography.bodyLarge)
            Text(
                "Kept in Inami when you save",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LyricsToggle(
    lyrics: String,
    intoFile: Boolean,
    embed: Boolean,
    enabled: Boolean,
    onEmbedChange: (Boolean) -> Unit,
) {
    val haptic = LocalHapticController.current
    val synced = remember(lyrics) { SyncedLineRegex.containsMatchIn(lyrics) }
    val lines = remember(lyrics) { lyrics.lineSequence().count(String::isNotBlank) }
    SegmentedListItem(
        index = 0,
        count = 1,
        enabled = enabled,
        onClick = {
            haptic.toggleSwitch()
            onEmbedChange(!embed)
        },
        onClickLabel = when {
            intoFile -> if (embed) "Don't embed lyrics" else "Embed lyrics"
            else -> if (embed) "Leave lyrics out" else "Save lyrics"
        },
    ) {
        Icon(Icons.Outlined.Lyrics, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(if (intoFile) "Embed found lyrics" else "Save found lyrics", style = MaterialTheme.typography.bodyLarge)
            Text(
                buildString {
                    append(if (synced) "Synced" else "Plain")
                    append(" · $lines lines")
                    if (intoFile && !embed) append(" · Only in Inami, not in the file")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        InamiSwitch(checked = embed, onCheckedChange = null, enabled = enabled)
    }
}

private val SyncedLineRegex = Regex("""^\[\d{1,2}:\d{2}""", RegexOption.MULTILINE)

@Composable
internal fun SongTagEditorToolbar(
    editor: SongTagEditorState,
    bottomInset: Dp,
    onRevertAll: () -> Unit,
    onEnrich: () -> Unit,
    onStopEnriching: () -> Unit,
    onSave: () -> Unit,
) {
    val motion = InamiMotion.current
    val colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
    HorizontalFloatingToolbar(
        expanded = true,
        colors = colors,
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets(bottom = bottomInset)))
            .padding(bottom = 16.dp),
        floatingActionButton = {
            FloatingToolbarDefaults.VibrantFloatingActionButton(
                onClick = { if (editor.canSave) onSave() },
                containerColor = if (editor.canSave || editor.saving) {
                    colors.fabContainerColor
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (editor.canSave || editor.saving) {
                    colors.fabContentColor
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                },
            ) {
                AnimatedContent(
                    targetState = editor.saving,
                    transitionSpec = { fadeIn(motion.fastEffects()).togetherWith(fadeOut(motion.fastEffects())) },
                    label = "saveFab",
                ) { saving ->
                    if (saving) {
                        LoadingIndicator(modifier = Modifier.size(32.dp), color = LocalContentColor.current)
                    } else {
                        Icon(Icons.Rounded.Check, contentDescription = "Save")
                    }
                }
            }
        },
    ) {
        InamiTooltip("Undo all changes") {
            IconButton(
                onClick = onRevertAll,
                enabled = (editor.hasChanges || editor.enriching) && !editor.saving,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo all changes")
            }
        }
        CompositionLocalProvider(LocalContentColor provides colors.toolbarContentColor) {
            TextButton(
                onClick = if (editor.enriching) onStopEnriching else onEnrich,
                enabled = !editor.saving && !editor.preparingCover,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.toolbarContentColor),
                modifier = Modifier.alpha(if (editor.saving) 0.6f else 1f),
            ) {
                AnimatedContent(
                    targetState = editor.enriching,
                    transitionSpec = { fadeIn(motion.fastEffects()).togetherWith(fadeOut(motion.fastEffects())) },
                    label = "enrichAction",
                ) { enriching ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (enriching) Icons.Rounded.Stop else Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(if (enriching) "Stop" else "Enrich")
                    }
                }
            }
        }
    }
}
