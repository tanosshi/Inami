package com.tanos.inami.feature.shell.settings

import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.component.InamiTooltip
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.data.RepositoryState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.PluginType
import com.tanos.inami.provider.ui.LocalProviders

private enum class PluginFilter(val label: String, val types: Set<PluginType>, val empty: String) {
    ALL("All", emptySet(), "No plugins available."),
    SOURCES("Sources", setOf(PluginType.SOURCE, PluginType.METADATA), "No sources available."),
    THEMES("Themes", setOf(PluginType.THEME), "No themes available yet."),
}

@Composable
internal fun PluginsSettings(viewModel: PluginsViewModel = hiltViewModel()) {
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var showLink by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(PluginFilter.ALL) }
    var expandedRepository by rememberSaveable { mutableStateOf<String?>(null) }
    var details by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmEverything by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            haptic.successPulse()
            viewModel.consumeMessage()
        }
    }

    val canAdd = viewModel.canAddRepositories
    val plugins = remember(catalog.repositories) { catalog.repositories.flatMap { it.plugins } }
    val updates = remember(catalog) { catalog.updates }
    val loading = catalog.repositories.any { it.loading }

    PluginsHero(
        installedCount = catalog.installed.size,
        updateCount = updates.size,
        loading = loading,
        canAdd = canAdd,
        onRefresh = viewModel::refresh,
        onUpdateAll = viewModel::updateAll,
        onAddRepository = { showAdd = true },
        onInstallLink = { showLink = true },
    )

    SettingsSubheader(stringResource(R.string.settings_repositories))
    if (catalog.repositories.isEmpty()) {
        SettingsNote(if (canAdd) stringResource(R.string.settings_no_repositories_yet_add_one_you_trust) else stringResource(R.string.settings_no_repositories))
    }
    catalog.repositories.forEach { repository ->
        key(repository.source.url) {
            val expanded = expandedRepository == repository.source.url
            val pendingCount = remember(repository.plugins) { viewModel.pendingIn(repository).size }
            RepositoryCard(
                repository = repository,
                expanded = expanded,
                removable = canAdd,
                pendingCount = pendingCount,
                downloading = repository.source.url in state.bulkRepositories,
                onToggle = { expandedRepository = if (expanded) null else repository.source.url },
                onRefresh = viewModel::refresh,
                onDownloadEverything = { confirmEverything = repository.source.url },
                onRemove = {
                    expandedRepository = null
                    viewModel.removeRepository(repository.source)
                },
            )
        }
    }

    if (plugins.isNotEmpty() || loading) {
        SettingsSubheader(stringResource(R.string.settings_browse))
        PluginFilterRow(selected = filter, onSelect = { filter = it })
        val groups = remember(plugins, filter) {
            plugins.filter { filter.types.isEmpty() || it.entry.type in filter.types }
                .groupBy { pluginGroup(it.entry) }
                .toList()
                .sortedWith(compareBy({ pluginGroupRank(it.first) }, { it.first }))
        }
        when {
            groups.isEmpty() && loading -> Box(
                Modifier.settingsRole(SettingsItemRole.PLAIN).fillMaxWidth().padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) { LoadingIndicator() }
            groups.isEmpty() -> SettingsNote(filter.empty)
            else -> groups.forEach { (group, members) ->
                if (groups.size > 1) key(group) { PluginGroupHeader(group, members) }
                members.forEach { plugin ->
                    key(viewModel.key(plugin)) {
                        PluginRow(
                            plugin = plugin,
                            busy = viewModel.key(plugin) in state.busyIds,
                            onInstall = { confirm = viewModel.key(plugin) },
                            onDetails = { details = viewModel.key(plugin) },
                            onRemove = { plugin.installed?.let(viewModel::uninstall) },
                            onApply = plugin.installed
                                ?.takeIf { it.type == PluginType.THEME }
                                ?.let { installed -> { viewModel.applyTheme(installed) } },
                        )
                    }
                }
            }
        }
    }

    val linked = catalog.fromLinks
    if (linked.isNotEmpty()) {
        SettingsSubheader(stringResource(R.string.settings_from_links))
        linked.forEach { installed ->
            key(installed.repositoryUrl, installed.id) {
                val busy = "${installed.repositoryUrl}/${installed.id}" in state.busyIds
                val look = remember(installed) { installed.look() }
                SettingsNavigationRow(
                    icon = pluginIcon(installed.type),
                    leading = { PluginAvatar(look, installed = true) },
                    title = installed.name,
                    subtitle = stringResource(R.string.settings_installed, installed.repositoryUrl.removePrefix("https://")),
                    onClick = { details = "${installed.repositoryUrl}/${installed.id}" },
                    iconContainer = MaterialTheme.colorScheme.primaryContainer,
                    iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                    trailing = {
                        InstalledActions(
                            busy = busy,
                            onApply = if (installed.type == PluginType.THEME) ({ viewModel.applyTheme(installed) }) else null,
                            onRemove = {
                                viewModel.uninstallUnlessNeeded(installed) { details = "${installed.repositoryUrl}/${installed.id}" }
                            },
                        )
                    },
                )
            }
        }
    }

    confirm?.let { key ->
        plugins.firstOrNull { viewModel.key(it) == key }?.let { plugin ->
            InstallPluginDialog(
                plugin = plugin,
                onConfirm = {
                    confirm = null
                    viewModel.install(plugin)
                },
                onDismiss = { confirm = null },
            )
        }
    }
    state.linkPreview?.let { plugin ->
        InstallPluginDialog(plugin = plugin, onConfirm = viewModel::installLinked, onDismiss = viewModel::dismissLink)
    }
    details?.let { key ->
        val installed = catalog.installed.firstOrNull { "${it.repositoryUrl}/${it.id}" == key }
        if (installed == null) {
            LaunchedEffect(key) { details = null }
        } else {
            val listing = plugins.firstOrNull { viewModel.key(it) == key }
            val stops by remember(installed) { viewModel.stopsWithout(installed) }.collectAsStateWithLifecycle(emptyList())
            InstalledPluginDialog(
                installed = installed,
                stopsWithout = stops,
                entry = listing?.entry,
                repositoryName = listing?.repository?.name ?: installed.repositoryUrl.removePrefix("https://"),
                optionLabels = viewModel.optionLabels,
                onApply = if (installed.type == PluginType.THEME) {
                    {
                        details = null
                        viewModel.applyTheme(installed)
                    }
                } else {
                    null
                },
                onRemove = {
                    details = null
                    viewModel.uninstall(installed)
                },
                onDismiss = { details = null },
            )
        }
    }
    confirmEverything?.let { url ->
        val repository = catalog.repositories.firstOrNull { it.source.url == url }
        val pending = remember(repository?.plugins) { repository?.let(viewModel::pendingIn).orEmpty() }
        if (repository == null || pending.isEmpty()) {
            LaunchedEffect(url) { confirmEverything = null }
        } else {
            DownloadEverythingDialog(
                repositoryName = repository.source.name,
                plugins = pending,
                onConfirm = {
                    confirmEverything = null
                    viewModel.downloadEverything(repository)
                },
                onDismiss = { confirmEverything = null },
            )
        }
    }

    val incoming = state.incomingRepository
    if (canAdd && (showAdd || incoming != null)) {
        AddressDialog(
            icon = Icons.Rounded.AddLink,
            title = stringResource(R.string.settings_add_repository),
            message = stringResource(R.string.settings_only_add_repositories_you_trust),
            label = stringResource(R.string.settings_repository_address),
            confirmLabel = stringResource(R.string.settings_add_2),
            initialUrl = incoming.orEmpty(),
            working = state.addingRepository,
            error = state.addError,
            onConfirm = viewModel::addRepository,
            onDismiss = {
                showAdd = false
                viewModel.dismissAdd()
            },
        )
    }
    LaunchedEffect(state.addedCount) {
        if (state.addedCount > 0) showAdd = false
    }
    if (canAdd && showLink && state.linkPreview == null) {
        AddressDialog(
            icon = Icons.Rounded.Link,
            title = stringResource(R.string.settings_install_from_link),
            message = null,
            label = stringResource(R.string.settings_plugin_file_link),
            confirmLabel = stringResource(R.string.settings_check),
            initialUrl = "",
            working = state.checkingLink,
            error = state.linkError,
            onConfirm = viewModel::previewLink,
            onDismiss = {
                showLink = false
                viewModel.dismissLink()
            },
        )
    }
    LaunchedEffect(state.linkPreview) {
        if (state.linkPreview != null) showLink = false
    }
}

internal fun pluginIcon(type: PluginType): ImageVector = when (type) {
    PluginType.THEME -> Icons.Rounded.Palette
    PluginType.SOURCE -> Icons.Rounded.Lyrics
    PluginType.METADATA -> Icons.Rounded.Extension
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PluginsHero(
    installedCount: Int,
    updateCount: Int,
    loading: Boolean,
    canAdd: Boolean,
    onRefresh: () -> Unit,
    onUpdateAll: () -> Unit,
    onAddRepository: () -> Unit,
    onInstallLink: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    Column(
        modifier = Modifier
            .settingsRole(SettingsItemRole.PLAIN)
            .fillMaxWidth()
            .background(colors.primaryContainer, MaterialTheme.shapes.extraLargeIncreased)
            .padding(20.dp)
            .animateContentSize(motion.spatial()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                modifier = Modifier.size(56.dp).background(colors.primary, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Extension, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_plugins), style = MaterialTheme.typography.headlineSmallEmphasized, color = colors.onPrimaryContainer)
                Text(
                    text = when {
                        installedCount == 0 -> stringResource(R.string.settings_nothing_installed_yet)
                        updateCount == 0 -> "$installedCount installed"
                        else -> stringResource(R.string.settings_installed_2, installedCount, updateCount, if (updateCount == 1) "update" else "updates")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onPrimaryContainer.copy(alpha = 0.8f),
                )
                Text(
                    text = stringResource(R.string.settings_sources_for_song_info_themes_are_here),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onPrimaryContainer.copy(alpha = 0.8f),
                )
            }
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (loading) {
                    LoadingIndicator(Modifier.size(32.dp), color = colors.primary)
                } else {
                    InamiTooltip(stringResource(R.string.settings_check_for_updates)) {
                        IconButton(
                            onClick = { haptic.quickClick(); onRefresh() },
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.iconButtonColors(contentColor = colors.onPrimaryContainer),
                        ) { Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.settings_check_for_updates)) }
                    }
                }
            }
        }
        AnimatedVisibility(visible = updateCount > 0) {
            Button(
                onClick = { haptic.quickClick(); onUpdateAll() },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                ButtonIconLabel(Icons.Rounded.SystemUpdateAlt, if (updateCount == 1) stringResource(R.string.settings_update_2) else stringResource(R.string.settings_update_all))
            }
        }
        if (canAdd) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { haptic.quickClick(); onAddRepository() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { ButtonIconLabel(Icons.Rounded.AddLink, stringResource(R.string.settings_repository)) }
                FilledTonalButton(
                    onClick = { haptic.quickClick(); onInstallLink() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { ButtonIconLabel(Icons.Rounded.Link, stringResource(R.string.settings_from_link)) }
            }
        }
    }
}

@Composable
private fun RowScope.ButtonIconLabel(icon: ImageVector, label: String) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RepositoryCard(
    repository: RepositoryState,
    expanded: Boolean,
    removable: Boolean,
    pendingCount: Int,
    downloading: Boolean,
    onToggle: () -> Unit,
    onRefresh: () -> Unit,
    onDownloadEverything: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val surface = rememberSettingsCardSurface()
    val failed = repository.error != null
    val subtitle = when {
        repository.loading -> stringResource(R.string.settings_checking)
        failed -> listOfNotNull(
            repository.error,
            if (repository.fromApp) stringResource(R.string.sources_these_come_with_inami) else null,
        ).joinToString(" ")
        else -> {
            val count = repository.plugins.size
            val installed = repository.plugins.count { it.installed != null }
            buildString {
                append(if (count == 1) stringResource(R.string.settings_1_plugin) else "$count plugins")
                if (installed > 0) append(stringResource(R.string.settings_installed_3, installed))
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, colors.surfaceContainer, RectangleShape)
            .clickable(interactionSource = surface.interactionSource, indication = LocalIndication.current) {
                haptic.quickClick()
                onToggle()
            }
            .padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 14.dp)
            .animateContentSize(motion.spatial()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsIconTile(
                icon = if (failed) Icons.Rounded.CloudOff else Icons.Rounded.Storefront,
                container = if (failed) colors.surfaceContainerHighest else colors.secondaryContainer,
                tint = if (failed) colors.onSurfaceVariant else colors.onSecondaryContainer,
            )
            Column(Modifier.weight(1f)) {
                Text(repository.source.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = if (expanded || failed) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (repository.loading) {
                    LoadingIndicator(Modifier.size(28.dp))
                } else {
                    InamiTooltip(if (failed) stringResource(R.string.settings_retry) else stringResource(R.string.settings_refresh)) {
                        IconButton(
                            onClick = { haptic.quickClick(); onRefresh() },
                            shapes = IconButtonDefaults.shapes(),
                            colors = if (failed) IconButtonDefaults.filledTonalIconButtonColors() else IconButtonDefaults.iconButtonColors(),
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = if (failed) stringResource(R.string.settings_retry) else stringResource(R.string.settings_refresh),
                                tint = if (failed) colors.onSecondaryContainer else colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (expanded) {
            Column(Modifier.padding(start = 64.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    repository.source.url.removePrefix("https://"),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!failed && repository.plugins.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = { haptic.quickClick(); onDownloadEverything() },
                            enabled = pendingCount > 0 && !downloading && !repository.loading,
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            when {
                                downloading -> {
                                    LoadingIndicator(Modifier.size(ButtonDefaults.IconSize))
                                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                                    Text(stringResource(R.string.settings_downloading_2), maxLines = 1)
                                }
                                pendingCount == 0 -> ButtonIconLabel(Icons.Rounded.DoneAll, stringResource(R.string.settings_all_installed))
                                else -> ButtonIconLabel(Icons.Rounded.Download, stringResource(R.string.settings_download_everything_2))
                            }
                        }
                    }
                    if (removable) {
                        TextButton(
                            onClick = { haptic.quickClick(); onRemove() },
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                        ) { ButtonIconLabel(Icons.Rounded.DeleteOutline, stringResource(R.string.settings_remove)) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PluginFilterRow(selected: PluginFilter, onSelect: (PluginFilter) -> Unit) {
    val haptic = LocalHapticController.current
    val options = PluginFilter.entries
    Row(
        modifier = Modifier.settingsRole(SettingsItemRole.PLAIN).fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            ToggleButton(
                checked = option == selected,
                onCheckedChange = {
                    if (option != selected) {
                        haptic.quickClick()
                        onSelect(option)
                    }
                },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .semantics { role = Role.RadioButton },
            ) {
                Text(option.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PluginRow(
    plugin: AvailablePlugin,
    busy: Boolean,
    onInstall: () -> Unit,
    onDetails: () -> Unit,
    onRemove: () -> Unit,
    onApply: (() -> Unit)?,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val entry = plugin.entry
    val installed = plugin.installed
    val updated = remember(entry.updated) { formatPluginDate(entry.updated) }
    val look = remember(entry) { entry.look() }
    val subtitle = when {
        !plugin.compatible -> stringResource(R.string.settings_needs_a_newer_inami)
        installed == null -> entry.description.ifBlank { entry.hosts.joinToString().ifBlank { stringResource(R.string.settings_built_into_inami) } }
        plugin.updatable -> updated?.let { stringResource(R.string.settings_update_ready, it) } ?: stringResource(R.string.settings_update_ready_2)
        else -> updated?.let { stringResource(R.string.settings_installed_updated, it) } ?: stringResource(R.string.settings_installed_4)
    }
    SettingsNavigationRow(
        icon = pluginIcon(entry.type),
        leading = { PluginAvatar(look, installed = installed != null) },
        title = entry.name,
        subtitle = subtitle,
        onClick = { if (installed == null) onInstall() else onDetails() },
        enabled = plugin.compatible || installed != null,
        iconContainer = if (installed != null) colors.primaryContainer else colors.secondaryContainer,
        iconTint = if (installed != null) colors.onPrimaryContainer else colors.onSecondaryContainer,
        trailing = {
            when {
                busy -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(28.dp)) }
                installed == null -> FilledTonalButton(
                    onClick = { haptic.quickClick(); onInstall() },
                    enabled = plugin.compatible,
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.settings_install_2)) }
                plugin.updatable -> Button(onClick = { haptic.quickClick(); onInstall() }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.settings_update_2))
                }
                else -> InstalledActions(busy = false, onApply = onApply, onRemove = onRemove)
            }
        },
    )
}

@Composable
private fun PluginGroupHeader(group: String, members: List<AvailablePlugin>) {
    val installed = members.count { it.installed != null }
    Row(
        modifier = Modifier.settingsRole(SettingsItemRole.HEADER).fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            group,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            if (installed == 0) "${members.size}" else stringResource(R.string.settings_of_installed, installed, members.size),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InstalledActions(busy: Boolean, onApply: (() -> Unit)?, onRemove: () -> Unit) {
    val haptic = LocalHapticController.current
    if (busy) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(28.dp)) }
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onApply != null) {
            InamiTooltip(stringResource(R.string.settings_apply)) {
                IconButton(
                    onClick = { haptic.quickClick(); onApply() },
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(),
                ) { Icon(Icons.Rounded.Brush, contentDescription = stringResource(R.string.settings_apply)) }
            }
        }
        InamiTooltip(stringResource(R.string.settings_remove)) {
            IconButton(onClick = { haptic.quickClick(); onRemove() }, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.settings_remove), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AddressDialog(
    icon: ImageVector,
    title: String,
    message: String?,
    label: String,
    confirmLabel: String,
    initialUrl: String,
    working: Boolean,
    error: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    val scanner = LocalProviders.current.qrScanner
    val launchScan = scanner?.rememberScanLauncher { scanned -> url = scanned }
    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        icon = { Icon(icon, contentDescription = null) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(label) },
                    placeholder = { Text(stringResource(R.string.settings_https)) },
                    singleLine = true,
                    enabled = !working,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (url.isNotBlank() && !working) onConfirm(url) }),
                    trailingIcon = launchScan?.let { launch ->
                        {
                            InamiTooltip(stringResource(R.string.settings_scan_a_qr_code)) {
                                IconButton(onClick = launch, enabled = !working, shapes = IconButtonDefaults.shapes()) {
                                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = stringResource(R.string.settings_scan_a_qr_code))
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(url) }, enabled = url.isNotBlank() && !working, shapes = ButtonDefaults.shapes()) {
                if (working) {
                    LoadingIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text(confirmLabel)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !working, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) } },
    )
}
