package com.tanos.inami.feature.shell.settings.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupPreview
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.HeroButton
import com.tanos.inami.designsystem.component.InamiCheckRow
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiRowIcon
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiSheetContent
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.feature.shell.R
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ExportBackupContent(
    catalog: BackupCatalog,
    onExport: (BackupExportSelection) -> Unit,
    title: String = stringResource(R.string.settings_create_a_backup),
    subtitle: String = stringResource(R.string.settings_pick_exactly_what_travels_with_this_file),
    action: String = stringResource(R.string.settings_back_up),
    heavySongInfo: Boolean = false,
) {
    val texts = backupTexts()
    val parts = remember(catalog, texts, heavySongInfo) { catalog.toParts(texts, heavySongInfo) }
    BackupPicker(
        parts = parts,
        title = title,
        subtitle = subtitle,
        note = stringResource(R.string.backup_music_files_not_included),
        action = { action },
        onConfirm = { onExport(it.toExportSelection()) },
    )
}

@Composable
internal fun ImportBackupContent(
    uri: String,
    preview: BackupPreview,
    onImport: (String, BackupImportSelection) -> Unit,
) {
    val texts = backupTexts()
    val parts = remember(preview, texts) { preview.toParts(texts) }
    val madeAt = remember(preview) {
        preview.madeAtSec?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it * 1_000)) }
    }
    val restoreAll = stringResource(R.string.backup_restore_everything)
    val restoreSome = stringResource(R.string.backup_restore_selected)
    BackupPicker(
        parts = parts,
        title = stringResource(R.string.settings_restore_a_backup),
        subtitle = madeAt?.let { stringResource(R.string.backup_made_on, it) } ?: stringResource(R.string.settings_turn_off_anything_to_keep_as_is),
        note = stringResource(R.string.backup_settings_are_replaced),
        action = { everything -> if (everything) restoreAll else restoreSome },
        onConfirm = { onImport(uri, it.toImportSelection()) },
    )
}

@Composable
private fun backupTexts(): BackupTexts {
    val resources = LocalResources.current
    return remember(resources) {
        BackupTexts(
            smart = { resources.getString(R.string.settings_smart, it) },
            history = resources.getString(R.string.settings_play_counts_and_listening_history),
            usage = resources.getString(R.string.settings_what_you_use_in_inami),
            usageDetail = resources.getString(R.string.settings_counted_on_this_phone_only_for_backups),
            stats = resources.getString(R.string.settings_play_counts_listening_history_and_what),
        )
    }
}

private sealed interface BackupLine {
    val key: String

    data class Part(val part: BackupPart) : BackupLine {
        override val key get() = "part-${part.kind}"
    }

    data class Choice(val item: BackupItem) : BackupLine {
        override val key get() = item.key
    }
}

/** What goes in or comes out: everything in one tap, or part by part down to a single playlist. */
@Composable
private fun BackupPicker(
    parts: List<BackupPart>,
    title: String,
    subtitle: String,
    note: String,
    action: (everything: Boolean) -> String,
    onConfirm: (Set<String>) -> Unit,
) {
    val motion = InamiMotion.current
    var choosing by rememberSaveable { mutableStateOf(false) }
    var openPart by rememberSaveable { mutableStateOf<BackupPartKind?>(null) }
    var picked by rememberSaveable { mutableStateOf(parts.everything) }
    val chosen = remember(picked) { picked.toHashSet() }
    val lines = remember(parts, choosing, openPart) {
        parts.flatMap { part ->
            listOf(BackupLine.Part(part)) +
                if (choosing && openPart == part.kind) part.items.map(BackupLine::Choice) else emptyList()
        }
    }
    val everythingLabel = stringResource(R.string.backup_everything)
    val chooseLabel = stringResource(R.string.backup_choose)
    InamiSheetContent(title = title, subtitle = subtitle, scrollable = false) {
        InamiConnectedChoiceGroup(
            options = listOf(false, true),
            selected = choosing,
            onSelect = { choose ->
                choosing = choose
                if (!choose) {
                    picked = parts.everything
                    openPart = null
                }
            },
            label = { if (it) chooseLabel else everythingLabel },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            itemsIndexed(lines, key = { _, line -> line.key }, contentType = { _, line -> line::class }) { index, line ->
                val placement = Modifier.animateItem(
                    fadeInSpec = motion.effects(),
                    placementSpec = motion.spatial(),
                    fadeOutSpec = motion.effects(),
                )
                when (line) {
                    is BackupLine.Part -> PartRow(
                        part = line.part,
                        index = index,
                        count = lines.size,
                        chosen = line.part.items.count { it.key in chosen },
                        open = if (choosing) openPart == line.part.kind else null,
                        onSwitch = { on ->
                            choosing = true
                            val keys = line.part.items.mapTo(HashSet()) { it.key }
                            picked = picked.filterNot(keys::contains) + if (on) line.part.whole else emptyList()
                        },
                        onOpen = { openPart = line.part.kind.takeUnless { it == openPart } },
                        modifier = placement,
                    )
                    is BackupLine.Choice -> InamiCheckRow(
                        index = index,
                        count = lines.size,
                        title = line.item.label,
                        detail = line.item.detail,
                        checked = line.item.key in chosen,
                        onCheckedChange = { on -> picked = if (on) picked + line.item.key else picked - line.item.key },
                        modifier = placement.padding(start = 12.dp),
                    )
                }
            }
        }
        Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HeroButton(
            label = action(!choosing),
            primary = true,
            enabled = picked.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { onConfirm(picked.toSet()) }
    }
}

/** The row opens the part's own list while choosing; the switch always takes the whole part. */
@Composable
private fun PartRow(
    part: BackupPart,
    index: Int,
    count: Int,
    chosen: Int,
    open: Boolean?,
    onSwitch: (Boolean) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier,
) {
    val haptic = LocalHapticController.current
    val title = stringResource(
        when (part.kind) {
            BackupPartKind.SETTINGS -> R.string.settings_settings
            BackupPartKind.PLAYLISTS -> R.string.settings_playlists
            BackupPartKind.STATS -> R.string.shell_listening_stats
            BackupPartKind.SONG_INFO -> R.string.backup_song_info
        },
    )
    val opens = open != null && part.items.size > 1
    val state = stringResource(if (open == true) R.string.backup_list_open else R.string.backup_list_closed)
    SegmentedListItem(
        index = index,
        count = count,
        modifier = if (opens) modifier.semantics { stateDescription = state } else modifier,
        onClick = {
            if (opens) {
                if (open == true) haptic.sectionClose() else haptic.sectionOpen()
                onOpen()
            } else {
                haptic.quickClick()
                onSwitch(chosen == 0)
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        InamiRowIcon(part.kind.icon)
        InamiRowText(
            title = title,
            detail = when {
                part.kind == BackupPartKind.SONG_INFO && chosen == part.items.size -> stringResource(R.string.backup_lyrics_covers_credits)
                part.items.size == 1 -> part.items.single().label
                else -> stringResource(R.string.backup_chosen_of, chosen, part.items.size)
            },
        )
        InamiSwitch(
            checked = chosen > 0,
            onCheckedChange = {
                haptic.quickClick()
                onSwitch(it)
            },
        )
    }
}
