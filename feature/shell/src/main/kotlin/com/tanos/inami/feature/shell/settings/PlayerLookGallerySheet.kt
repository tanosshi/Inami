package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.SavedPlayerLook

/** What the picker shows as selected: a built-in look, else a saved one, else neither (a custom look). */
internal data class ActiveLook(val preset: PlayerLookPreset?, val saved: SavedPlayerLook?) {
    val isCustom: Boolean get() = preset == null && saved == null
}

internal fun AppSettings.activeLook(): ActiveLook {
    val preset = PlayerLookPreset.detect(this)
    return ActiveLook(preset, if (preset == null) savedPlayerLooks.firstOrNull { it.matches(this) } else null)
}

internal fun ActiveLook.name(): String = preset?.title ?: saved?.name ?: "Custom look"

/** The player looks this build offers: the play build leaves out the ones modelled on other apps. */
internal fun availablePlayerLooks(play: Boolean): List<PlayerLookPreset> =
    if (play) PlayerLookPreset.entries.filterNot { it.isVendor } else PlayerLookPreset.entries

private enum class LookRowAction { APPLY, RENAME, SHARE, DELETE }

/**
 * Every look in one place: save what you have, then pick, rename, share or delete. Each row draws the real
 * player paused, so a preset is judged by what it does rather than by a placeholder glyph.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerLookGallerySheet(
    active: ActiveLook,
    savedLooks: List<SavedPlayerLook>,
    presets: List<PlayerLookPreset>,
    customLook: PlayerLookSnapshot?,
    onDismiss: () -> Unit,
    onSaveCurrent: () -> Unit,
    onApplyPreset: (PlayerLookPreset) -> Unit,
    onApplySaved: (SavedPlayerLook) -> Unit,
    onApplyCustom: (PlayerLookSnapshot) -> Unit,
    onRenameSaved: (SavedPlayerLook) -> Unit,
    onShareSaved: (SavedPlayerLook) -> Unit,
    onDeleteSaved: (SavedPlayerLook) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var menuFor by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Presets", style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(
                        "Pick a look, or keep the one you built for later.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(onClick = onSaveCurrent, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.size(10.dp))
                        Text("Save current look")
                    }
                }
            }
            if (customLook != null) {
                item {
                    GalleryRow(
                        title = "Custom",
                        subtitle = "Your look before you picked a preset",
                        selected = active.isCustom,
                        onClick = { if (!active.isCustom) onApplyCustom(customLook) },
                    )
                }
            }
            if (savedLooks.isNotEmpty()) {
                item {
                    Text(
                        "Yours",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(savedLooks, key = { it.id }) { saved ->
                    Box {
                        GalleryRow(
                            title = saved.name,
                            subtitle = "Saved preset",
                            selected = active.saved?.id == saved.id,
                            badge = Icons.Rounded.Bookmark,
                            onClick = { if (active.saved?.id != saved.id) onApplySaved(saved) },
                            onMenu = { menuFor = saved.id },
                        )
                        SavedLookMenu(
                            expanded = menuFor == saved.id,
                            applied = active.saved?.id == saved.id,
                            onDismiss = { menuFor = null },
                            onAction = { action ->
                                menuFor = null
                                when (action) {
                                    LookRowAction.APPLY -> if (active.saved?.id != saved.id) onApplySaved(saved)
                                    LookRowAction.RENAME -> onRenameSaved(saved)
                                    LookRowAction.SHARE -> onShareSaved(saved)
                                    LookRowAction.DELETE -> onDeleteSaved(saved)
                                }
                            },
                        )
                    }
                }
            }
            item {
                Text(
                    "Built in",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            items(presets, key = { it.name }) { preset ->
                GalleryRow(
                    title = preset.title,
                    subtitle = preset.description,
                    selected = preset == active.preset,
                    onClick = { if (preset != active.preset) onApplyPreset(preset) },
                )
            }
        }
    }
}

@Composable
private fun SavedLookMenu(
    expanded: Boolean,
    applied: Boolean,
    onDismiss: () -> Unit,
    onAction: (LookRowAction) -> Unit,
) {
    InamiDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        InamiDropdownMenuItem(
            text = if (applied) "Applied" else "Apply",
            leadingIcon = { Icon(if (applied) Icons.Filled.Check else Icons.Rounded.Brush, contentDescription = null) },
            enabled = !applied,
            onClick = { onAction(LookRowAction.APPLY) },
        )
        InamiDropdownMenuItem(
            text = "Rename",
            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
            onClick = { onAction(LookRowAction.RENAME) },
        )
        InamiDropdownMenuItem(
            text = "Share",
            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
            onClick = { onAction(LookRowAction.SHARE) },
        )
        HorizontalDivider()
        InamiDropdownMenuItem(
            text = "Delete",
            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            onClick = { onAction(LookRowAction.DELETE) },
        )
    }
}

@Composable
private fun GalleryRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    badge: ImageVector? = null,
    onMenu: (() -> Unit)? = null,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
                .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (badge != null) {
                        Icon(badge, contentDescription = "Saved preset", modifier = Modifier.size(14.dp))
                    }
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Icon(Icons.Filled.Check, contentDescription = "Applied", tint = MaterialTheme.colorScheme.primary)
            }
            if (onMenu != null) {
                IconButton(onClick = onMenu) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More ways to use “$title”")
                }
            }
        }
    }
}

/** The built-in looks as cards, for the rail beside the preview on a tablet. */
@Composable
internal fun PlayerLookPresetRail(
    presets: List<PlayerLookPreset>,
    selected: PlayerLookPreset?,
    onApply: (PlayerLookPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(presets, key = { it.name }) { preset ->
            PresetCard(
                title = preset.title,
                selected = preset == selected,
                onClick = { if (preset != selected) onApply(preset) },
            )
        }
    }
}

@Composable
internal fun PresetCard(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.width(112.dp).height(56.dp),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Box(Modifier.fillMaxSize().padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
            Text(
                title,
                style = if (selected) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
