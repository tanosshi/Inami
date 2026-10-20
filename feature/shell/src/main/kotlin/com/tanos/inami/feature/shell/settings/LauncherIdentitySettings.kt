package com.tanos.inami.feature.shell.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.LocalHapticController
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LauncherIdentitySettings(viewModel: LauncherIdentityViewModel = hiltViewModel()) {
    val (icon, name) = viewModel.selection.collectAsStateWithLifecycle().value
    val haptic = LocalHapticController.current

    SettingsSubheader("App icon & name")
    SettingsNote("Some launchers move the home-screen shortcut back to the app drawer when this changes.")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
    ) {
        LauncherIcon.entries.forEach { option ->
            LauncherIconTile(
                icon = option,
                name = name,
                selected = option == icon,
                onClick = { haptic.toggleSwitch(); viewModel.select(icon = option) },
                modifier = Modifier.weight(1f),
            )
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LauncherName.entries.forEach { option ->
            val selected = option == name
            FilterChip(
                selected = selected,
                onClick = { haptic.toggleSwitch(); viewModel.select(name = option) },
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

@Composable
private fun LauncherIconTile(
    icon: LauncherIcon,
    name: LauncherName,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, icon) { value = context.loadLauncherIcon(icon, name) }
    val corner by animateDpAsState(if (selected) 28.dp else 18.dp, label = "launcher-icon-corner")
    val scale by animateFloatAsState(if (selected) 1f else 0.9f, label = "launcher-icon-scale")
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(corner),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 14.dp),
        ) {
            Box(Modifier.size(56.dp).scale(scale), contentAlignment = Alignment.Center) {
                bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.size(56.dp)) }
            }
            Text(
                icon.label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private suspend fun Context.loadLauncherIcon(icon: LauncherIcon, name: LauncherName): ImageBitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val component = ComponentName(packageName, LauncherAliases.className(icon, name))
            packageManager.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS)
                .loadIcon(packageManager)
                .toBitmap(width = 168, height = 168)
                .asImageBitmap()
        }.getOrNull()
    }
