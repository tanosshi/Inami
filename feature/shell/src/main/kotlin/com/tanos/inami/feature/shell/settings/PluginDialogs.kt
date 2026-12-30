package com.tanos.inami.feature.shell.settings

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
import androidx.compose.material.icons.rounded.PriorityHigh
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.designsystem.health.displayName
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.FeatureId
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
        labels.forEach { label -> SuggestionChip(onClick = {}, label = { Text(label) }, shape = cardShapes.extraLargeIncreased) }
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
        type == PluginType.THEME -> Text(stringResource(R.string.settings_changes_the_apps_colours_only_contacts_no), style = MaterialTheme.typography.bodyMedium)
        type == PluginType.SOURCE && hosts.isEmpty() -> Text(stringResource(R.string.settings_turns_on_a_service_built_into_inami), style = MaterialTheme.typography.bodyMedium)
        hosts.isEmpty() -> Text(stringResource(R.string.settings_contacts_no_servers), style = MaterialTheme.typography.bodyMedium)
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
        title = { Text(if (plugin.installed == null) stringResource(R.string.settings_install, entry.name) else stringResource(R.string.settings_update, entry.name), style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (entry.description.isNotBlank()) Text(entry.description, style = MaterialTheme.typography.bodyMedium)
                HostConsent(entry.type, entry.hosts)
                if (entry.hosts.isNotEmpty()) Footnote(stringResource(R.string.settings_nothing_is_sent_until_you_install_it))
                Footnote(metaLine(entry.version, entry.updated, entry.author, entry.license, plugin.repository.name))
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, shapes = ButtonDefaults.shapes()) { Text(if (plugin.installed == null) stringResource(R.string.settings_install_2) else stringResource(R.string.settings_update_2)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) } },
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
        title = { Text(stringResource(R.string.settings_download_everything), style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    buildString {
                        append(stringResource(R.string.settings_installs_from, plugins.size, if (plugins.size == 1) "plugin" else "plugins", repositoryName))
                        if (updates > 0) append(stringResource(R.string.settings_including, updates, if (updates == 1) "update" else "updates"))
                        append('.')
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                SectionLabel(stringResource(R.string.settings_plugins))
                ChipFlow(plugins.map { it.entry.name })
                if (hosts.isEmpty()) {
                    Text(stringResource(R.string.settings_none_of_them_contact_any_servers), style = MaterialTheme.typography.bodyMedium)
                } else {
                    SectionLabel(stringResource(R.string.settings_servers))
                    Text(SENT_DATA, style = MaterialTheme.typography.bodyMedium)
                    ChipFlow(hosts)
                    Footnote(stringResource(R.string.settings_each_plugin_only_contacts_its_own_servers))
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_download)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) } },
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
        title = { Text(installed.name, style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                entry?.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                SectionLabel(stringResource(R.string.settings_what_you_agreed_to))
                HostConsent(installed.type, installed.hosts)
                if (turnsOn.isNotEmpty()) {
                    SectionLabel(stringResource(R.string.settings_turns_on))
                    ChipFlow(turnsOn)
                }
                installed.theme?.let { theme ->
                    val seed = remember(theme.seedColor) { parsePluginColor(theme.seedColor) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (seed != null) Box(Modifier.size(20.dp).background(seed, CircleShape))
                        Text(
                            listOfNotNull(
                                theme.seedColor.uppercase(),
                                stringResource(R.string.settings_pure_black).takeIf { theme.amoledDark },
                                theme.cornerRadiusDp?.let { stringResource(R.string.settings_dp_corners, it) },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                installed.credit?.let { credit ->
                    SectionLabel(stringResource(R.string.settings_credit))
                    Text(credit.text, style = MaterialTheme.typography.bodyMedium)
                }
                Footnote(metaLine(installed.version, entry?.updated ?: installed.updated, entry?.author, entry?.license, repositoryName))
                if (stopsWithout.isEmpty()) {
                    Footnote(stringResource(R.string.settings_uninstall_it_any_time_to_stop))
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PriorityHigh, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(
                            stringResource(R.string.settings_without_it_will_stop_working_its_your, stopsWithout.joinToString(" and ") { it.displayName }),
                            style = MaterialTheme.typography.bodyMediumEmphasized,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (onApply != null) {
                Button(onClick = onApply, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_apply)) }
            } else {
                Button(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_done)) }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onRemove,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                modifier = Modifier.heightIn(min = 40.dp),
            ) { Text(stringResource(R.string.settings_uninstall)) }
        },
    )
}

