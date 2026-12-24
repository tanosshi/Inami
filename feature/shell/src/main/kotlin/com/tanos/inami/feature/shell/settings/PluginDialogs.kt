package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.health.displayName
import com.tanos.inami.model.FeatureId
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.model.InstalledPlugin
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.PluginIndexEntry
import com.tanos.inami.model.PluginType

private const val SENT_DATA =
    "Sends the song's title, artist, album, length and ISRC (or the lyrics, for translation sources) and your IP address only to:"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipFlow(labels: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEach { label -> SuggestionChip(onClick = {}, label = { Text(label) }, shape = MaterialTheme.shapes.extraLargeIncreased) }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Footnote(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun HostConsent(type: PluginType, hosts: List<String>) {
    when {
        type == PluginType.THEME -> Text("Changes the app's colours only. Contacts no servers.", style = MaterialTheme.typography.bodyMedium)
        type == PluginType.SOURCE && hosts.isEmpty() -> Text("Turns on a service built into Inami.", style = MaterialTheme.typography.bodyMedium)
        hosts.isEmpty() -> Text("Contacts no servers.", style = MaterialTheme.typography.bodyMedium)
        else -> {
            Text(SENT_DATA, style = MaterialTheme.typography.bodyMedium)
            ChipFlow(hosts)
        }
    }
}

private fun metaLine(version: Int, updated: String, author: String?, license: String?, repository: String?): String =
    listOfNotNull(
        formatPluginDate(updated)?.let { "Updated $it" } ?: "Version $version",
        author?.takeIf { it.isNotBlank() }?.let { "by $it" },
        license?.takeIf { it.isNotBlank() },
        repository,
    ).joinToString(" · ")

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InstallPluginDialog(plugin: AvailablePlugin, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val entry = plugin.entry
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { PluginAvatar(remember(entry) { entry.look() }, installed = plugin.installed != null) },
        title = { Text(if (plugin.installed == null) "Install ${entry.name}?" else "Update ${entry.name}?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (entry.description.isNotBlank()) Text(entry.description, style = MaterialTheme.typography.bodyMedium)
                HostConsent(entry.type, entry.hosts)
                if (entry.hosts.isNotEmpty()) Footnote("Nothing is sent until you install it. Uninstall it any time to stop.")
                Footnote(metaLine(entry.version, entry.updated, entry.author, entry.license, plugin.repository.name))
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, shapes = ButtonDefaults.shapes()) { Text(if (plugin.installed == null) "Install" else "Update") }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

/** Everything a repository would install at once, with every host those plugins may contact. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadEverythingDialog(
    repositoryName: String,
    plugins: List<AvailablePlugin>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val hosts = remember(plugins) { plugins.flatMap { it.entry.hosts }.distinct().sorted() }
    val updates = plugins.count { it.updatable }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Download, contentDescription = null) },
        title = { Text("Download everything?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    buildString {
                        append("Installs ${plugins.size} ${if (plugins.size == 1) "plugin" else "plugins"} from $repositoryName")
                        if (updates > 0) append(", including $updates ${if (updates == 1) "update" else "updates"}")
                        append('.')
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                SectionLabel("Plugins")
                ChipFlow(plugins.map { it.entry.name })
                if (hosts.isEmpty()) {
                    Text("None of them contact any servers.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    SectionLabel("Servers")
                    Text(SENT_DATA, style = MaterialTheme.typography.bodyMedium)
                    ChipFlow(hosts)
                    Footnote("Each plugin only contacts its own servers. Uninstall any of them to stop.")
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, shapes = ButtonDefaults.shapes()) { Text("Download") }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InstalledPluginDialog(
    installed: InstalledPlugin,
    entry: PluginIndexEntry?,
    repositoryName: String,
    optionLabels: Map<MetadataEnricherOption, String>,
    stopsWithout: List<FeatureId>,
    onApply: (() -> Unit)?,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val turnsOn = remember(installed.source, optionLabels) {
        installed.source?.let { source ->
            source.options.map { optionLabels[it] ?: it.name.lowercase().replace('_', ' ') } + source.translations.map { it.label }
        }.orEmpty()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { PluginAvatar(remember(installed, entry) { entry?.look() ?: installed.look() }, installed = true) },
        title = { Text(installed.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                entry?.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                SectionLabel("What you agreed to")
                HostConsent(installed.type, installed.hosts)
                if (turnsOn.isNotEmpty()) {
                    SectionLabel("Turns on")
                    ChipFlow(turnsOn)
                }
                installed.theme?.let { theme ->
                    val seed = remember(theme.seedColor) { parsePluginColor(theme.seedColor) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (seed != null) Box(Modifier.size(20.dp).background(seed, CircleShape))
                        Text(
                            listOfNotNull(
                                theme.seedColor.uppercase(),
                                "pure black".takeIf { theme.amoledDark },
                                theme.cornerRadiusDp?.let { "$it dp corners" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                installed.credit?.let { credit ->
                    SectionLabel("Credit")
                    Text(credit.text, style = MaterialTheme.typography.bodyMedium)
                }
                Footnote(metaLine(installed.version, entry?.updated ?: installed.updated, entry?.author, entry?.license, repositoryName))
                if (stopsWithout.isEmpty()) {
                    Footnote("Uninstall it any time to stop.")
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PriorityHigh, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(
                            "Without it, ${stopsWithout.joinToString(" and ") { it.displayName }} will stop working. It's your only source.",
                            style = MaterialTheme.typography.bodyMediumEmphasized,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (onApply != null) {
                Button(onClick = onApply, shapes = ButtonDefaults.shapes()) { Text("Apply") }
            } else {
                Button(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Done") }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onRemove,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                modifier = Modifier.heightIn(min = 40.dp),
            ) { Text("Uninstall") }
        },
    )
}

