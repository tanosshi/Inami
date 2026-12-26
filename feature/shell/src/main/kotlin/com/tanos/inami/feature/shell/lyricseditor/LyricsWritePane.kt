package com.tanos.inami.feature.shell.lyricseditor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.LyricsDocument
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.model.PlaybackPositionState

/** The words, one line per row; times stay with their lines behind the scenes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LyricsWritePane(
    state: LyricsEditorState,
    player: EditorPlayback,
    position: State<PlaybackPositionState>,
    actions: LyricsEditorActions,
    bottomInset: Dp,
) {
    val colors = MaterialTheme.colorScheme
    val document = state.document
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(document.text)) }
    // Undo, a paste and stripped LRC tags change the text from outside the field; the cursor stays where it can.
    val shown = if (field.text == document.text) field else {
        TextFieldValue(document.text, TextRange(field.selection.end.coerceAtMost(document.text.length)))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // With the keyboard up on a phone on its side, the text needs every row there is.
        val onlyText = maxHeight < ShortPane && WindowInsets.isImeVisible
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets(bottom = bottomInset)))
                .padding(start = 16.dp, end = 16.dp, bottom = if (onlyText) 8.dp else EditorBarClearance),
        ) {
            Box(Modifier.weight(1f)) {
                TextField(
                    value = shown,
                    onValueChange = { value ->
                        field = value
                        if (value.text != document.text) actions.setText(value.text)
                    },
                    readOnly = state.saving,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(lineHeight = MaterialTheme.typography.titleLarge.lineHeight),
                    placeholder = { Text("Write or paste the lyrics here, one line per row.") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = cardShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerHigh,
                        unfocusedContainerColor = colors.surfaceContainer,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxSize().semantics { contentDescription = "Lyrics" },
                )
                PasteButton(visible = document.lines.isEmpty(), actions, Modifier.align(Alignment.BottomStart))
            }
            if (!onlyText) WriteStatus(document)
        }
        if (!onlyText) LyricsEditorBar(state, player, position, actions, bottomInset, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun PasteButton(visible: Boolean, actions: LyricsEditorActions, modifier: Modifier) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(motion.fastSpatial()) + fadeIn(motion.fastEffects()),
        exit = scaleOut(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
        modifier = modifier.padding(12.dp),
    ) {
        FilledTonalButton(
            onClick = {
                haptic.quickClick()
                actions.replaceAll(context.copiedText())
            },
            shapes = ButtonDefaults.shapes(),
        ) {
            Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text("Paste lyrics")
        }
    }
}

@Composable
private fun WriteStatus(document: LyricsDocument) {
    val sung = remember(document) { document.sungLines }
    val untimed = remember(document) { document.untimedLines }
    Column(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = when {
                sung == 0 -> "No lines yet"
                untimed == sung -> "${lineCount(sung)}, not synced yet"
                untimed == 0 -> "${lineCount(sung)}, all synced"
                else -> "${lineCount(sung)}, $untimed without a time"
            },
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.primary,
        )
        if (document.hasWordTiming) {
            Text(
                "A line you change keeps its start time but loses its word-by-word timing.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun lineCount(count: Int): String = if (count == 1) "1 line" else "$count lines"
