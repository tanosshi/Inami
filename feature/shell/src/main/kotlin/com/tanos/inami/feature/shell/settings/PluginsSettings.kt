package com.tanos.inami.feature.shell.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.InstalledPlugin
import com.tanos.inami.model.PluginType
import com.tanos.inami.provider.ui.LocalProviders

/** Plugin repositories, and the sources, metadata providers and themes they offer. All of it is data; nothing runs. */
@Composable
internal fun PluginsSettings(viewModel: PluginsViewModel = hiltViewModel()) {
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    var showAdd by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            haptic.successPulse()
            viewModel.consumeMessage()
        }
    }

    val plugins = catalog.repositories.flatMap { it.plugins }
    val loading = catalog.repositories.any { it.loading }
    val canAdd = viewModel.canAddRepositories
    var showLink by rememberSaveable { mutableStateOf(false) }

    SettingsSubheader("Repositories")
    catalog.repositories.forEach { repository ->
        val count = repository.plugins.size
        SettingsNavigationRow(
            icon = if (repository.error != null) Icons.Rounded.CloudOff else Icons.Rounded.Storefront,
            title = repository.source.name,
            subtitle = when {
                repository.loading -> "Checking ${repository.source.url.removePrefix("https://")}…"
                else -> repository.error ?: when (count) {
                    0 -> "No plugins yet"
                    1 -> "1 plugin"
                    else -> "$count plugins"
                }
            },
            onClick = viewModel::refresh,
            iconContainer = if (repository.error != null) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
            iconTint = if (repository.error != null) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
            trailing = {
                when {
                    repository.loading -> LoadingIndicator(Modifier.size(28.dp))
                    canAdd -> TextButton(
                        onClick = { haptic.quickClick(); viewModel.removeRepository(repository.source) },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Remove") }
                    else -> TextButton(onClick = { haptic.quickClick(); viewModel.refresh() }, shapes = ButtonDefaults.shapes()) {
                        Text("Refresh")
                    }
                }
            },
        )
    }
    if (canAdd) {
        if (catalog.repositories.isEmpty()) {
            SettingsNote("No repositories yet. Add the address of a plugin repository you trust to browse its sources and themes.")
        }
        SettingsActionRow(
            title = "Add a repository",
            subtitle = if (LocalProviders.current.qrScanner != null) {
                "Paste its address, open an inami.app/add-repo link or scan its QR code"
            } else {
                "Paste its address or open an inami.app/add-repo link"
            },
            actionLabel = "Add",
            onClick = { showAdd = true },
            icon = Icons.Rounded.AddLink,
        )
        SettingsActionRow(
            title = "Install from a link",
            subtitle = "A direct link to one plugin file: a source, a JSON, HTML or plain-text provider, or a theme",
            actionLabel = "Open",
            onClick = { showLink = true },
            icon = Icons.Rounded.Link,
        )
    }

    if (catalog.updates.isNotEmpty()) {
        SettingsActionRow(
            title = "Updates available",
            subtitle = catalog.updates.joinToString { it.entry.name },
            actionLabel = "Update all",
            onClick = viewModel::updateAll,
            icon = Icons.Rounded.SystemUpdateAlt,
        )
    }

    if (catalog.repositories.isNotEmpty()) {
        PluginSection(
            title = "Sources",
            empty = if (loading) "Loading…" else "No sources available.",
            note = "Sources turn on the lyrics, artwork, tag and translation services built into Inami. Nothing is used until you install it; " +
                "fine-tune them in Metadata and Translation.",
            plugins = plugins.filter { it.entry.type == PluginType.SOURCE },
            busyIds = state.busyIds,
            key = viewModel::key,
            onInstall = { confirm = viewModel.key(it) },
            onRemove = viewModel::uninstall,
        )
        PluginSection(
            title = "Metadata providers",
            empty = if (loading) "Loading…" else "No metadata providers available.",
            note = "Installed providers appear under Metadata › Customize enricher.",
            plugins = plugins.filter { it.entry.type == PluginType.METADATA },
            busyIds = state.busyIds,
            key = viewModel::key,
            onInstall = { confirm = viewModel.key(it) },
            onRemove = viewModel::uninstall,
        )
        PluginSection(
            title = "Themes",
            empty = if (loading) "Loading…" else "No themes available yet.",
            note = null,
            plugins = plugins.filter { it.entry.type == PluginType.THEME },
            busyIds = state.busyIds,
            key = viewModel::key,
            onInstall = { confirm = viewModel.key(it) },
            onRemove = viewModel::uninstall,
            onApply = viewModel::applyTheme,
        )
    }

    val linked = catalog.fromLinks
    if (linked.isNotEmpty()) {
        SettingsSubheader("Installed from links")
        linked.forEach { installed ->
            SettingsNavigationRow(
                icon = pluginIcon(installed.type),
                title = installed.name,
                subtitle = installed.repositoryUrl.removePrefix("https://"),
                onClick = { if (installed.type == PluginType.THEME) viewModel.applyTheme(installed) },
                trailing = {
                    if ("${installed.repositoryUrl}/${installed.id}" in state.busyIds) {
                        LoadingIndicator(Modifier.size(28.dp))
                    } else {
                        TextButton(onClick = { haptic.quickClick(); viewModel.uninstall(installed) }, shapes = ButtonDefaults.shapes()) {
                            Text("Remove")
                        }
                    }
                },
            )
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

    val incoming = state.incomingRepository
    if (canAdd && (showAdd || incoming != null)) {
        AddressDialog(
            icon = Icons.Rounded.AddLink,
            title = "Add a plugin repository",
            message = "Only add repositories you trust. Inami checks every plugin's hash and the servers it may contact, " +
                "and never runs code from a repository.",
            label = "Repository address",
            confirmLabel = "Add",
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
            title = "Install from a link",
            message = "Paste the address of one plugin file. Inami shows what it is and which servers it contacts before anything is installed.",
            label = "Plugin file address",
            confirmLabel = "Check",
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

private fun pluginIcon(type: PluginType): ImageVector = when (type) {
    PluginType.THEME -> Icons.Rounded.Palette
    PluginType.SOURCE -> Icons.Rounded.Lyrics
    PluginType.METADATA -> Icons.Rounded.Extension
}

@Composable
private fun PluginSection(
    title: String,
    empty: String,
    note: String?,
    plugins: List<AvailablePlugin>,
    busyIds: Set<String>,
    key: (AvailablePlugin) -> String,
    onInstall: (AvailablePlugin) -> Unit,
    onRemove: (InstalledPlugin) -> Unit,
    onApply: ((InstalledPlugin) -> Unit)? = null,
) {
    SettingsSubheader(title)
    if (plugins.isEmpty()) {
        SettingsNote(empty)
        return
    }
    note?.let { SettingsNote(it) }
    plugins.forEach { plugin ->
        PluginRow(
            plugin = plugin,
            busy = key(plugin) in busyIds,
            onInstall = { onInstall(plugin) },
            onRemove = { plugin.installed?.let(onRemove) },
            onApply = onApply?.let { apply -> plugin.installed?.let { installed -> { apply(installed) } } },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PluginRow(
    plugin: AvailablePlugin,
    busy: Boolean,
    onInstall: () -> Unit,
    onRemove: () -> Unit,
    onApply: (() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val entry = plugin.entry
    val subtitle = buildString {
        append(entry.description.ifBlank { entry.hosts.joinToString() })
        if (!plugin.compatible) append(" · needs a newer Inami")
    }
    SettingsNavigationRow(
        icon = pluginIcon(entry.type),
        title = entry.name,
        subtitle = subtitle,
        onClick = { if (plugin.installed == null || plugin.updatable) onInstall() else onApply?.invoke() },
        enabled = plugin.compatible,
        trailing = {
            when {
                busy -> LoadingIndicator(Modifier.size(28.dp))
                plugin.installed == null -> FilledTonalButton(
                    onClick = { haptic.quickClick(); onInstall() },
                    enabled = plugin.compatible,
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Install") }
                plugin.updatable -> FilledTonalButton(onClick = { haptic.quickClick(); onInstall() }, shapes = ButtonDefaults.shapes()) {
                    Text("Update")
                }
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onApply != null) {
                        TextButton(onClick = { haptic.quickClick(); onApply() }, shapes = ButtonDefaults.shapes()) { Text("Apply") }
                    }
                    TextButton(onClick = { haptic.quickClick(); onRemove() }, shapes = ButtonDefaults.shapes()) { Text("Remove") }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InstallPluginDialog(plugin: AvailablePlugin, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val entry = plugin.entry
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(pluginIcon(entry.type), contentDescription = null) },
        title = { Text(if (plugin.installed == null) "Install ${entry.name}?" else "Update ${entry.name}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (entry.description.isNotBlank()) Text(entry.description, style = MaterialTheme.typography.bodyMedium)
                if (entry.type == PluginType.SOURCE && entry.hosts.isEmpty()) {
                    Text("It turns on a source that is already part of Inami.", style = MaterialTheme.typography.bodyMedium)
                } else if (entry.hosts.isEmpty()) {
                    Text("It doesn't contact any server.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("It will only contact:", style = MaterialTheme.typography.labelLarge)
                    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        entry.hosts.forEach { host -> AssistChip(onClick = {}, label = { Text(host) }, shape = RoundedCornerShape(32.dp)) }
                    }
                }
                Text(
                    listOfNotNull(
                        "Version ${entry.version}",
                        entry.author.takeIf { it.isNotBlank() }?.let { "by $it" },
                        entry.license.takeIf { it.isNotBlank() },
                        "from ${plugin.repository.name}",
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, shapes = ButtonDefaults.shapes()) { Text(if (plugin.installed == null) "Install" else "Update") }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AddressDialog(
    icon: ImageVector,
    title: String,
    message: String,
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(message, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(label) },
                    placeholder = { Text("https://…") },
                    singleLine = true,
                    enabled = !working,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (url.isNotBlank()) onConfirm(url) }),
                    trailingIcon = launchScan?.let { launch ->
                        {
                            IconButton(onClick = launch, enabled = !working, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan a QR code")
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
        dismissButton = { TextButton(onClick = onDismiss, enabled = !working, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}
