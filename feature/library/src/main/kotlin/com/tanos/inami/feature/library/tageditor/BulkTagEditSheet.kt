@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.tanos.inami.feature.library.tageditor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.countOf
import com.tanos.inami.data.FileWriteAccess
import com.tanos.inami.data.MetadataFileApplyPhase
import com.tanos.inami.data.SharedTagChange
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.library.files.rememberFileWriteAccessLauncher

/**
 * Gives several songs the same artist, album, genre or year. The writing belongs to the app, not to this sheet:
 * closing it lets the run go on. [onDismiss] gets whether a run was started from here.
 */
@Composable
fun BulkTagEditSheet(
    songIds: Set<Long>,
    onDismiss: (started: Boolean) -> Unit,
    viewModel: BulkTagEditViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val phase by viewModel.phase.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    var started by rememberSaveable { mutableStateOf(false) }
    var runSeen by rememberSaveable { mutableStateOf(false) }
    // Android's own dialog opens by itself only for a run that was started here, and once per question.
    var opensQuestions by rememberSaveable { mutableStateOf(false) }
    var openedAt by rememberSaveable { mutableIntStateOf(-1) }
    val askAndroid = rememberFileWriteAccessLauncher { granted ->
        if (granted) viewModel.goOn() else opensQuestions = false
    }
    val running = phase is MetadataFileApplyPhase.Applying || phase is MetadataFileApplyPhase.PermissionDenied

    LaunchedEffect(songIds) { viewModel.load(songIds) }
    LaunchedEffect(phase) {
        val current = phase
        if (running) runSeen = true
        if (started && runSeen && current == MetadataFileApplyPhase.Idle) onDismiss(true)
        if (started && current is MetadataFileApplyPhase.Completed && current.failed == 0) haptic.successPulse()
        if (current is MetadataFileApplyPhase.PermissionDenied && current.access is FileWriteAccess.MediaFiles &&
            opensQuestions && openedAt != current.completed
        ) {
            openedAt = current.completed
            askAndroid(current.access)
        }
    }

    val shown: MetadataFileApplyPhase? = when {
        running || (started && phase is MetadataFileApplyPhase.Completed) -> phase
        started -> MetadataFileApplyPhase.Applying(null, completed = 0, total = 0, applied = 0, failed = 0)
        else -> null
    }
    ModalBottomSheet(
        onDismissRequest = {
            if (started && phase is MetadataFileApplyPhase.Completed) viewModel.dismissResult()
            onDismiss(started)
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        AnimatedContent(
            targetState = shown,
            contentKey = { it?.let { phase -> phase::class } },
            transitionSpec = {
                (fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()))
                    .using(SizeTransform(clip = false) { _, _ -> motion.spatial() })
            },
            label = "bulkTagPhase",
        ) { current ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                when (current) {
                    null, MetadataFileApplyPhase.Idle -> BulkTagForm(songIds.size, summary) { change ->
                        haptic.quickClick()
                        started = true
                        opensQuestions = true
                        openedAt = -1
                        viewModel.start(songIds, change)
                    }
                    is MetadataFileApplyPhase.Applying -> WritingBody(current) {
                        haptic.quickClick()
                        viewModel.stop()
                    }
                    is MetadataFileApplyPhase.PermissionDenied -> AccessBody(
                        phase = current,
                        onStop = {
                            haptic.quickClick()
                            viewModel.stop()
                        },
                        onAllow = {
                            haptic.quickClick()
                            opensQuestions = true
                            askAndroid(current.access)
                        },
                    )
                    is MetadataFileApplyPhase.Completed -> DoneBody(current) {
                        haptic.quickClick()
                        viewModel.dismissResult()
                        onDismiss(true)
                    }
                }
            }
        }
    }
}

@Composable
private fun BulkTagForm(songs: Int, summary: BulkTagSummary?, onStart: (SharedTagChange) -> Unit) {
    val haptic = LocalHapticController.current
    var artist by rememberSaveable { mutableStateOf("") }
    var album by rememberSaveable { mutableStateOf("") }
    var genres by rememberSaveable { mutableStateOf("") }
    var year by rememberSaveable { mutableStateOf("") }
    var confirming by remember { mutableStateOf<SharedTagChange?>(null) }
    val change = remember(artist, album, genres, year) { sharedTagChange(artist, album, genres, year) }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, MaterialShapes.Cookie9Sided.toShape()),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "%,d".format(songs),
                style = when {
                    songs < 100 -> MaterialTheme.typography.headlineMediumEmphasized
                    songs < 1_000 -> MaterialTheme.typography.titleLargeEmphasized
                    else -> MaterialTheme.typography.titleSmallEmphasized
                }.tabularFigures(),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                "Edit tags",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                "Every chosen song gets what you type. A field you leave empty stays as it is.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    Surface(shape = cardShapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BulkTagField("Artist", artist, summary?.artist) { artist = it }
            BulkTagField("Album", album, summary?.album) { album = it }
            BulkTagField("Genre", genres, summary?.genres, hint = "Separate several with commas") { genres = it }
            BulkTagField(
                label = "Year",
                value = year,
                now = summary?.year,
                error = "Use four digits, like 2024".takeUnless { isUsableYear(year) },
                number = true,
            ) { typed -> year = typed.filter(Char::isDigit).take(4) }
        }
    }

    val height = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = {
            haptic.quickClick()
            confirming = change
        },
        enabled = change != null,
        shapes = buttonShapesFor(height),
        contentPadding = ButtonDefaults.contentPaddingFor(height),
        modifier = Modifier.fillMaxWidth().heightIn(min = height),
    ) { Text("Change ${countOf(songs, "song")}", style = ButtonDefaults.textStyleFor(height)) }

    confirming?.let { wanted ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text("Change ${countOf(songs, "song")}?") },
            text = {
                Text("The ${wanted.fieldNames()} of ${if (songs == 1) "this song is" else "these songs are"} replaced, also inside the files. This can't be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = null
                        onStart(wanted)
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Change") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        confirming = null
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Cancel") }
            },
        )
    }
}

private fun SharedTagChange.fieldNames(): String {
    val names = listOfNotNull(
        "artist".takeIf { artist != null },
        "album".takeIf { album != null },
        "genre".takeIf { genres != null },
        "year".takeIf { year != null },
    )
    return if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString() + " and " + names.last()
}

@Composable
private fun BulkTagField(
    label: String,
    value: String,
    now: String?,
    hint: String? = null,
    error: String? = null,
    number: Boolean = false,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        shape = cardShapes.medium,
        modifier = Modifier.fillMaxWidth(),
        supportingText = {
            Text(
                error ?: hint?.takeIf { value.isNotEmpty() } ?: now ?: "Reading the songs…",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        keyboardOptions = KeyboardOptions(
            capitalization = if (number) KeyboardCapitalization.None else KeyboardCapitalization.Words,
            keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
            imeAction = if (number) ImeAction.Done else ImeAction.Next,
        ),
    )
}

@Composable
private fun WritingBody(phase: MetadataFileApplyPhase.Applying, onStop: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "%,d".format(phase.completed),
            style = MaterialTheme.typography.displayMediumEmphasized.tabularFigures(),
        )
        Text(
            if (phase.total == 0) "Getting ready" else "of ${countOf(phase.total, "song")} written",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (phase.total > 0) {
        val progress by animateFloatAsState(
            targetValue = phase.completed.toFloat() / phase.total,
            animationSpec = InamiMotion.current.slowEffects(),
            label = "bulkTagProgress",
        )
        LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    } else {
        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
    }
    Text(
        phase.currentTitle ?: "Goes on when you close this",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    FilledTonalButton(onClick = onStop, shapes = ButtonDefaults.shapes()) { Text("Stop") }
}

@Composable
private fun AccessBody(phase: MetadataFileApplyPhase.PermissionDenied, onStop: () -> Unit, onAllow: () -> Unit) {
    val access = phase.access
    BulkTagHeader(
        icon = Icons.Rounded.LockOpen,
        title = "Android needs your OK",
        detail = when (access) {
            is FileWriteAccess.MediaFiles -> "It asks once before Inami may change ${countOf(access.uris.size, "file")}."
            FileWriteAccess.Folder -> "Pick the folder that holds “${phase.currentTitle}” and let Inami use it."
            FileWriteAccess.PhoneStorage -> "Inami needs the storage permission to change your files."
        } + if (phase.completed > 0) " ${phase.completed} of ${countOf(phase.total, "song")} are done." else "",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onAllow, shapes = ButtonDefaults.shapes()) {
            Text(if (access == FileWriteAccess.Folder) "Pick folder" else "Allow")
        }
        TextButton(onClick = onStop, shapes = ButtonDefaults.shapes()) { Text("Stop here") }
    }
}

@Composable
private fun DoneBody(phase: MetadataFileApplyPhase.Completed, onDone: () -> Unit) {
    val failed = phase.failed > 0
    val left = phase.total - phase.applied - phase.failed
    BulkTagHeader(
        icon = if (failed) Icons.Rounded.PriorityHigh else Icons.Rounded.DoneAll,
        title = if (phase.applied == 0 && failed) "No song was changed" else "${countOf(phase.applied, "song")} changed",
        detail = buildList {
            if (failed) {
                val more = phase.failed - phase.failedTitles.size
                val names = phase.failedTitles.joinToString() + if (more > 0) " and $more more" else ""
                add("${countOf(phase.failed, "song")} couldn't be changed: $names")
                phase.problem?.let { add(it) }
            }
            if (left > 0) add("Stopped before the other ${countOf(left, "song")}")
        }.joinToString(". ").ifEmpty { "The files and your library have the new info." },
        failed = failed,
    )
    FilledTonalButton(onClick = onDone, shapes = ButtonDefaults.shapes()) { Text("Done") }
}

@Composable
private fun BulkTagHeader(icon: ImageVector, title: String, detail: String, failed: Boolean = false) {
    val container = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    val content = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Box(
            Modifier.size(56.dp).background(container, MaterialShapes.Cookie9Sided.toShape()),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = content) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
