package com.tanos.inami.feature.shell.settings.songinfo

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.FileInfoField
import com.tanos.inami.data.FileWriteAccess
import com.tanos.inami.data.MetadataFileApplyPhase
import com.tanos.inami.data.OldFileInfo
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsExplainer
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.storage.formatBytes
import com.tanos.inami.feature.shell.storage.rememberFileWriteAccessLauncher

private val CardShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(topStart = 32.dp, topEnd = 32.dp, bottomStart = 32.dp, bottomEnd = 12.dp)

private enum class FileQuestion { WRITE_FOR_GOOD, PUT_BACK, DELETE_OLD }

/** Writes what Inami found into the music files, and can put back what they held before. */
@Composable
internal fun WriteToFilesScreen(onNavigateUp: () -> Unit, viewModel: WriteToFilesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var question by rememberSaveable { mutableStateOf<FileQuestion?>(null) }
    // Android's own dialog opens by itself only for a run that was started here, and once per question.
    var opensQuestions by rememberSaveable { mutableStateOf(false) }
    var openedAt by rememberSaveable { mutableIntStateOf(-1) }
    val askAndroid = rememberFileWriteAccessLauncher { granted ->
        if (granted) viewModel.goOn() else opensQuestions = false
    }
    val phase = state.phase
    LaunchedEffect(phase) {
        if (phase !is MetadataFileApplyPhase.PermissionDenied || phase.access !is FileWriteAccess.MediaFiles) return@LaunchedEffect
        if (!opensQuestions || openedAt == phase.completed) return@LaunchedEffect
        openedAt = phase.completed
        askAndroid(phase.access)
    }

    fun begin(action: () -> Unit) {
        opensQuestions = true
        openedAt = -1
        action()
    }

    SongInfoScaffold(title = stringResource(R.string.settings_write_info_into_files), onNavigateUp = onNavigateUp) {
        if (phase != MetadataFileApplyPhase.Idle) {
            SettingsPlainItem {
                FileWriteCard(
                    phase = phase,
                    onStop = viewModel::stop,
                    onAllow = { access ->
                        opensQuestions = true
                        askAndroid(access)
                    },
                    onDone = viewModel::dismissResult,
                )
            }
        }
        if (phase is MetadataFileApplyPhase.Applying || phase is MetadataFileApplyPhase.PermissionDenied) return@SongInfoScaffold
        if (state.target == 0 && !state.onlyFolders) {
            SettingsPlainItem {
                InamiEmptyState(
                    message = stringResource(R.string.settings_nothing_to_write_yet),
                    hint = stringResource(R.string.settings_enrich_your_songs_first_then_what_inami),
                    icon = Icons.Rounded.SaveAs,
                    compact = true,
                )
            }
        } else {
            FileWriteForm(state, viewModel) {
                if (state.keepOldInfo) begin(viewModel::start) else question = FileQuestion.WRITE_FOR_GOOD
            }
        }
        if (state.oldInfo.songs > 0) {
            OldInfoRows(
                old = state.oldInfo,
                onPutBack = { question = FileQuestion.PUT_BACK },
                onDelete = { question = FileQuestion.DELETE_OLD },
            )
        }
    }

    question?.let { asked ->
        FileQuestionDialog(asked, state, onDismiss = { question = null }) {
            question = null
            when (asked) {
                FileQuestion.WRITE_FOR_GOOD -> begin(viewModel::start)
                FileQuestion.PUT_BACK -> begin(viewModel::putOldInfoBack)
                FileQuestion.DELETE_OLD -> viewModel.deleteOldInfo()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FileWriteForm(state: WriteToFilesState, viewModel: WriteToFilesViewModel, onStart: () -> Unit) {
    val haptic = LocalHapticController.current
    var choosing by rememberSaveable { mutableStateOf(false) }
    val picked = state.folders.filter { it.picked }
    SettingsExplainer(stringResource(R.string.settings_covers_lyrics_and_names_go_into_the))

    SettingsSubheader(stringResource(R.string.settings_which_songs))
    SettingsPlainItem {
        InamiConnectedChoiceGroup(
            options = listOf(false, true),
            selected = state.onlyFolders,
            onSelect = viewModel::setOnlyFolders,
            label = { if (it) "Chosen folders" else "All songs" },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    SettingsRevealedRows(state.onlyFolders) {
        SettingsNavigationRow(
            icon = Icons.Rounded.Folder,
            title = stringResource(R.string.settings_folders),
            subtitle = when (picked.size) {
                0 -> stringResource(R.string.settings_none_chosen_yet)
                1, 2, 3 -> picked.map { it.name }.joinWords()
                else -> "${picked.size} chosen"
            },
            onClick = { choosing = true },
        )
    }

    SettingsSubheader(stringResource(R.string.settings_what_to_write))
    FileInfoField.entries.forEach { field ->
        key(field) {
            CheckRow(
                title = field.title,
                subtitle = field.detail,
                checked = field in state.fields,
                onToggle = { viewModel.toggleField(field) },
            )
        }
    }

    SettingsSubheader(stringResource(R.string.settings_way_back))
    SwitchRow(
        title = stringResource(R.string.settings_keep_the_old_info),
        subtitle = stringResource(R.string.settings_you_can_put_it_back_later_takes),
        checked = state.keepOldInfo,
        onCheckedChange = viewModel::setKeepOldInfo,
        icon = Icons.Rounded.History,
    )
    SettingsPlainItem {
        val height = ButtonDefaults.MediumContainerHeight
        Button(
            onClick = {
                haptic.successPulse()
                onStart()
            },
            enabled = state.canStart,
            shapes = buttonShapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = height),
        ) {
            Text(
                text = when {
                    state.fields.isEmpty() -> stringResource(R.string.settings_tick_what_to_write)
                    state.onlyFolders && picked.isEmpty() -> stringResource(R.string.settings_choose_a_folder)
                    state.target == null -> stringResource(R.string.settings_write_into_files)
                    else -> stringResource(R.string.settings_write_into, files(state.target))
                },
                style = ButtonDefaults.textStyleFor(height).tabularFigures(),
            )
        }
    }
    FolderSheet(state.folders.takeIf { choosing }, onToggle = viewModel::toggleFolder) { choosing = false }
}

@Composable
private fun OldInfoRows(old: OldFileInfo, onPutBack: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    SettingsSubheader(stringResource(R.string.settings_old_info))
    SettingsPlainItem {
        Surface(
            shape = cardShapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                StateHeader(
                    icon = Icons.Rounded.History,
                    title = stringResource(R.string.settings_kept_for, songs(old.songs)),
                    detail = stringResource(R.string.settings_what_the_files_said_before, formatBytes(context, old.sizeBytes)),
                )
                CardActions {
                    QuietButton(stringResource(R.string.shell_delete), onDelete)
                    TonalButton(stringResource(R.string.settings_put_it_back), onPutBack)
                }
            }
        }
    }
}

@Composable
private fun FileWriteCard(
    phase: MetadataFileApplyPhase,
    onStop: () -> Unit,
    onAllow: (FileWriteAccess) -> Unit,
    onDone: () -> Unit,
) {
    val motion = InamiMotion.current
    Surface(shape = CardShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        AnimatedContent(
            targetState = phase,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()))
                    .using(SizeTransform(clip = false) { _, _ -> motion.spatial() })
            },
            label = "fileWritePhase",
        ) { shown ->
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (shown) {
                    MetadataFileApplyPhase.Idle -> Unit
                    is MetadataFileApplyPhase.Applying -> ApplyingBody(shown, onStop)
                    is MetadataFileApplyPhase.PermissionDenied -> PermissionBody(shown, onStop) { onAllow(shown.access) }
                    is MetadataFileApplyPhase.Completed -> ResultBody(shown, onDone)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ApplyingBody(phase: MetadataFileApplyPhase.Applying, onStop: () -> Unit) {
    BigNumber(
        phase.completed,
        when {
            phase.total == 0 -> stringResource(R.string.settings_starting_3)
            phase.restoring -> stringResource(R.string.settings_of_put_back, files(phase.total))
            else -> stringResource(R.string.settings_of_written, files(phase.total))
        },
    )
    if (phase.total > 0) {
        val progress by animateFloatAsState(
            targetValue = phase.completed.toFloat() / phase.total,
            animationSpec = InamiMotion.current.slowEffects(),
            label = "fileWriteProgress",
        )
        LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    } else {
        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
    }
    Text(
        phase.currentTitle ?: stringResource(R.string.settings_goes_on_when_you_leave_this_page),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    CardActions { TonalButton(stringResource(R.string.settings_stop), onStop) }
}

@Composable
private fun PermissionBody(phase: MetadataFileApplyPhase.PermissionDenied, onStop: () -> Unit, onAllow: () -> Unit) {
    val body = when (val access = phase.access) {
        is FileWriteAccess.MediaFiles ->
            if (access.uris.size == 1) stringResource(R.string.settings_it_asks_before_inami_may_change, phase.currentTitle)
            else stringResource(R.string.settings_it_asks_once_for_the_next, files(access.uris.size))
        FileWriteAccess.Folder -> stringResource(R.string.settings_pick_the_folder_with_and_let_inami, phase.currentTitle)
        FileWriteAccess.PhoneStorage -> stringResource(R.string.settings_inami_needs_the_storage_permission_to)
    }
    StateHeader(
        icon = Icons.Rounded.LockOpen,
        title = stringResource(R.string.settings_android_needs_your_ok),
        detail = if (phase.completed > 0) stringResource(R.string.settings_of_are_done, body, phase.completed.grouped(), files(phase.total)) else body,
    )
    CardActions {
        QuietButton(stringResource(R.string.shell_not_now), onStop)
        PrimaryButton(if (phase.access == FileWriteAccess.Folder) stringResource(R.string.settings_pick_folder) else stringResource(R.string.shell_allow), onAllow)
    }
}

@Composable
private fun ResultBody(phase: MetadataFileApplyPhase.Completed, onDone: () -> Unit) {
    val left = phase.total - phase.applied - phase.failed
    val failed = phase.failed > 0
    StateHeader(
        icon = if (failed) Icons.Rounded.PriorityHigh else Icons.Rounded.DoneAll,
        title = when {
            phase.applied == 0 && failed -> stringResource(R.string.settings_no_file_was_changed)
            phase.restoring -> stringResource(R.string.settings_old_info_is_back_in, files(phase.applied))
            else -> stringResource(R.string.settings_written_into, files(phase.applied))
        },
        detail = listOfNotNull(
            stringResource(R.string.settings_couldnt_be_changed, files(phase.failed)).takeIf { failed },
            phase.problem.takeIf { failed },
            stringResource(R.string.settings_stopped_before, files(left)).takeIf { left > 0 },
        ).joinToString(". ").ifEmpty { null },
        failed = failed,
    )
    CardActions { TonalButton(stringResource(R.string.settings_ok), onDone) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FolderSheet(folders: List<FolderChoice>?, onToggle: (Long) -> Unit, onDone: () -> Unit) {
    val haptic = LocalHapticController.current
    ClosingSheet(state = folders, onDismiss = onDone) { shown ->
        Text(
            stringResource(R.string.settings_which_folders),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            modifier = Modifier.semantics { heading() },
        )
        if (shown.isEmpty()) {
            InamiEmptyState(
                message = stringResource(R.string.settings_no_folders_with_enriched_songs),
                hint = stringResource(R.string.settings_enrich_your_songs_first),
                icon = Icons.Rounded.Folder,
                compact = true,
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            itemsIndexed(shown, key = { _, folder -> folder.id }) { index, folder ->
                SegmentedListItem(
                    checked = folder.picked,
                    onCheckedChange = {
                        haptic.toggleSwitch()
                        onToggle(folder.id)
                    },
                    shapes = ListItemDefaults.segmentedShapes(index = index, count = shown.size),
                    colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    leadingContent = { Checkbox(checked = folder.picked, onCheckedChange = null) },
                    trailingContent = { Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(24.dp)) },
                    supportingContent = { Text(songs(folder.songs)) },
                ) { Text(folder.name, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
        val height = ButtonDefaults.MediumContainerHeight
        Button(
            onClick = {
                haptic.quickClick()
                onDone()
            },
            shapes = buttonShapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height),
            modifier = Modifier.fillMaxWidth().heightIn(min = height),
        ) { Text(stringResource(R.string.shell_done), style = ButtonDefaults.textStyleFor(height)) }
    }
}

@Composable
private fun FileQuestionDialog(question: FileQuestion, state: WriteToFilesState, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val haptic = LocalHapticController.current
    val old = songs(state.oldInfo.songs)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (question) {
                    FileQuestion.WRITE_FOR_GOOD -> stringResource(R.string.settings_write_without_a_way_back)
                    FileQuestion.PUT_BACK -> stringResource(R.string.settings_put_the_old_info_back)
                    FileQuestion.DELETE_OLD -> stringResource(R.string.settings_delete_the_old_info)
                },
            )
        },
        text = {
            Text(
                when (question) {
                    FileQuestion.WRITE_FOR_GOOD ->
                        stringResource(R.string.settings_the_old_info_in_is_replaced_for, files(state.target ?: 0))
                    FileQuestion.PUT_BACK -> stringResource(R.string.settings_the_files_of_get_the_info_they, old)
                    FileQuestion.DELETE_OLD -> stringResource(R.string.settings_the_files_keep_what_inami_wrote, old)
                },
            )
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
        },
        confirmButton = {
            TextButton(
                onClick = { haptic.quickClick(); onConfirm() },
                shapes = ButtonDefaults.shapes(),
                colors = if (question == FileQuestion.PUT_BACK) {
                    ButtonDefaults.textButtonColors()
                } else {
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                },
            ) {
                Text(
                    when (question) {
                        FileQuestion.WRITE_FOR_GOOD -> stringResource(R.string.settings_write)
                        FileQuestion.PUT_BACK -> stringResource(R.string.settings_put_back)
                        FileQuestion.DELETE_OLD -> stringResource(R.string.shell_delete)
                    },
                )
            }
        },
    )
}

private val FileInfoField.title: String
    get() = when (this) {
        FileInfoField.COVER -> "Covers"
        FileInfoField.LYRICS -> "Lyrics"
        FileInfoField.GENRES -> "Genres"
        FileInfoField.NAMES -> "Names"
        FileInfoField.YEAR -> "Year"
    }

private val FileInfoField.detail: String?
    get() = when (this) {
        FileInfoField.COVER -> "Only covers Inami found"
        FileInfoField.NAMES -> "Title, artist and album"
        else -> null
    }

private fun files(count: Int): String = if (count == 1) "1 file" else "${count.grouped()} files"
