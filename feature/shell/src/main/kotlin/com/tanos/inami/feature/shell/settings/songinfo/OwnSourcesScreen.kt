package com.tanos.inami.feature.shell.settings.songinfo

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsRowText
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.rememberSettingsCardSurface
import com.tanos.inami.feature.shell.settings.settingsCardSurface
import com.tanos.inami.model.CustomMetadataProvider

/** Sources typed in on this phone. Plugins are not listed here. */
@Composable
internal fun OwnSourcesScreen(
    onAdd: () -> Unit,
    onNavigateUp: () -> Unit,
    viewModel: SongInfoSourcesViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val own = remember(settings?.customMetadataProviders) { settings?.customMetadataProviders?.filter { it.isOwn } }
    SongInfoScaffold(title = stringResource(R.string.settings_your_own_sources), onNavigateUp = onNavigateUp, snackbar = rememberUndoSnackbar(viewModel)) {
        val sources = own ?: return@SongInfoScaffold
        if (sources.isEmpty()) {
            SettingsPlainItem {
                InamiEmptyState(
                    message = stringResource(R.string.settings_no_sources_of_your_own),
                    hint = stringResource(R.string.settings_connect_a_web_address_that_returns_json),
                    icon = Icons.Rounded.Code,
                    actionLabel = stringResource(R.string.settings_add_a_source),
                    onAction = { haptic.sectionOpen(); onAdd() },
                )
            }
            return@SongInfoScaffold
        }
        SettingsSubheader(stringResource(R.string.settings_added_by_you))
        sources.forEach { source ->
            key(source.id) {
                OwnSourceRow(
                    source = source,
                    onToggle = { on -> viewModel.setSource(SourceRow(source.id, source.name, customIds = setOf(source.id)), on) },
                    onDelete = { viewModel.deleteOwnSource(source) },
                )
            }
        }
        SettingsNavigationRow(
            icon = Icons.Rounded.Add,
            title = stringResource(R.string.settings_add_a_source),
            subtitle = stringResource(R.string.settings_any_web_address_that_returns_json_html),
            onClick = onAdd,
        )
    }
}

@Composable
private fun OwnSourceRow(source: CustomMetadataProvider, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    val haptic = LocalHapticController.current
    val surface = rememberSettingsCardSurface()
    val host = remember(source.urlTemplate) { runCatching { source.urlTemplate.substringBefore('{').toUri().host }.getOrNull() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, MaterialTheme.colorScheme.surfaceContainer, RectangleShape)
            .toggleable(
                value = source.enabled,
                interactionSource = surface.interactionSource,
                indication = LocalIndication.current,
                role = Role.Switch,
            ) {
                haptic.toggleSwitch()
                onToggle(it)
            }
            .padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SettingsRowText(
            title = source.name,
            subtitle = listOfNotNull(source.category.title, host).joinToString(" · "),
            modifier = Modifier.weight(1f),
        )
        InamiTooltip(stringResource(R.string.settings_delete_2, source.name)) {
            IconButton(onClick = { haptic.quickClick(); onDelete() }, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.settings_delete_2, source.name))
            }
        }
        InamiSwitch(checked = source.enabled, onCheckedChange = null)
    }
}
