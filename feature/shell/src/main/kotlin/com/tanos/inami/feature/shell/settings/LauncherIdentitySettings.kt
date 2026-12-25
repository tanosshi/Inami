package com.tanos.inami.feature.shell.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.LauncherAliases
import com.tanos.inami.model.LauncherIcon
import com.tanos.inami.model.LauncherName
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class LauncherIdentityViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    val selection: StateFlow<Pair<LauncherIcon, LauncherName>> = settingsRepository.observeSettings()
        .map { LauncherIcon.fromId(it.launcherIconId) to LauncherName.fromId(it.launcherNameId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LauncherIcon.DEFAULT to LauncherName.INAMI)

    fun select(icon: LauncherIcon = selection.value.first, name: LauncherName = selection.value.second) {
        if (icon to name == selection.value) return
        viewModelScope.launch { settingsRepository.setLauncherIdentity(icon.id, name.id) }
    }
}

private val LauncherTileShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(20.dp)
private const val LauncherIconColumns = 4

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LauncherIdentitySettings(viewModel: LauncherIdentityViewModel = hiltViewModel()) {
    val (icon, name) = viewModel.selection.collectAsStateWithLifecycle().value
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    var expanded by rememberSaveable { mutableStateOf(false) }

    SettingsSubheader(stringResource(R.string.settings_app_icon_name))
    SettingsNote(stringResource(R.string.settings_some_launchers_remove_the_home_screen))
    // One Column so the grouped-column lays out grid and name chips as a single card.
    Column {
        AnimatedContent(
            targetState = expanded,
            transitionSpec = {
                (fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial(), initialScale = 0.96f))
                    .togetherWith(fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.96f))
            },
            label = "launcher-icon-grid",
        ) { isExpanded ->
            val shown = if (isExpanded) LauncherIcon.entries.toList() else collapsedIcons(icon)
            // The show-more tile is the grid's own last cell, so the affordance never sits alone under it.
            val cells: List<LauncherIcon?> = shown + null
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                cells.chunked(LauncherIconColumns).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        row.forEach { option ->
                            if (option == null) {
                                LauncherExpandTile(
                                    expanded = isExpanded,
                                    onClick = { expanded = !isExpanded },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                LauncherIconTile(
                                    icon = option,
                                    selected = option == icon,
                                    onClick = { haptic.quickClick(); viewModel.select(icon = option) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        repeat(LauncherIconColumns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 12.dp),
        ) {
            LauncherName.entries.forEach { option ->
                val selected = option == name
                FilterChip(
                    selected = selected,
                    onClick = { haptic.quickClick(); viewModel.select(name = option) },
                    label = { Text(option.label) },
                    leadingIcon = if (selected) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
private fun LauncherIconTile(
    icon: LauncherIcon,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, icon) { value = context.loadLauncherIcon(icon) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = when {
            pressed -> 0.94f
            selected -> 1.04f
            else -> 1f
        },
        animationSpec = motion.fastSpatial(),
        label = "launcherIconTileScale",
    )
    val elevation = animateDpAsState(
        targetValue = if (selected) 8.dp else 2.dp,
        animationSpec = motion.spatial(),
        label = "launcherIconTileElevation",
    )
    val ringColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = motion.effects(),
        label = "launcherIconTileRing",
    )
    val tileShape = LauncherTileShape
    Column(
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    shadowElevation = elevation.value.toPx()
                    shape = tileShape
                    clip = true
                }
                .selectable(
                    selected = selected,
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.RadioButton,
                    onClick = onClick,
                )
                .semantics { contentDescription = icon.label }
                .border(BorderStroke(2.5.dp, ringColor), LauncherTileShape),
            contentAlignment = Alignment.Center,
        ) {
            bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(0.78f)) }
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                enter = fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial()),
                exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial()),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .background(MaterialTheme.colorScheme.primary, badgeShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = icon.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** Collapsed: the first row minus its last cell, with the selected icon swapped in when it would be hidden. */
private fun collapsedIcons(selected: LauncherIcon): List<LauncherIcon> {
    val firstRow = LauncherIcon.entries.take(LauncherIconColumns - 1)
    return if (selected in firstRow) firstRow else firstRow.dropLast(1) + selected
}

/** The grid's last cell: expands the row into the full set, and collapses it again once open. */
@Composable
private fun LauncherExpandTile(
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = motion.fastSpatial(),
        label = "launcherExpandTileScale",
    )
    val tileShape = LauncherTileShape
    Column(
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    shape = tileShape
                    clip = true
                }
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = { haptic.quickClick(); onClick() },
                )
                .semantics {
                    contentDescription = if (expanded) "Show fewer icons" else "Show more icons"
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (expanded) stringResource(R.string.shell_show_less) else stringResource(R.string.settings_show_more),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            minLines = 2,
            maxLines = 2,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

private suspend fun Context.loadLauncherIcon(icon: LauncherIcon): ImageBitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val component = ComponentName(packageName, LauncherAliases.className(icon, LauncherName.INAMI))
            packageManager.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS)
                .loadIcon(packageManager)
                .toBitmap(width = 168, height = 168)
                .asImageBitmap()
        }.getOrNull()
    }
