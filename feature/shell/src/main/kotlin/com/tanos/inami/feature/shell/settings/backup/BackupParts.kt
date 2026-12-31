package com.tanos.inami.feature.shell.settings.backup

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupMetadataField
import com.tanos.inami.data.BackupPreview
import com.tanos.inami.data.BackupSettingsGroup

internal enum class BackupPartKind(val icon: ImageVector) {
    SETTINGS(Icons.Rounded.Tune),
    PLAYLISTS(Icons.AutoMirrored.Rounded.QueueMusic),
    STATS(Icons.Rounded.BarChart),
    SONG_INFO(Icons.Rounded.Sell),
}

/** [optIn] items are never part of "Everything"; they have to be picked by name. */
internal data class BackupItem(val key: String, val label: String, val detail: String? = null, val optIn: Boolean = false)

internal data class BackupPart(val kind: BackupPartKind, val items: List<BackupItem>) {
    val everything: List<String> get() = items.filterNot(BackupItem::optIn).map(BackupItem::key)

    /** What the part's own switch turns on; switching on an opt-in part is picking it. */
    val whole: List<String> get() = everything.ifEmpty { items.map(BackupItem::key) }
}

internal val List<BackupPart>.everything: List<String> get() = flatMap(BackupPart::everything)

private const val SETTINGS_KEY = "settings:"
private const val PLAYLIST_KEY = "playlist:"
private const val SMART_KEY = "smart:"
private const val INFO_KEY = "info:"
private const val STATS_KEY = "stats"
private const val USAGE_KEY = "usage"

/** Texts that come from resources, so the parts can be built and tested without a screen. */
internal data class BackupTexts(val smart: (String) -> String, val history: String, val usage: String, val usageDetail: String, val stats: String)

/** [heavySongInfo]: the copy goes over the network with a size limit, so song info only joins when picked. */
internal fun BackupCatalog.toParts(texts: BackupTexts, heavySongInfo: Boolean = false): List<BackupPart> = parts(
    settings = BackupSettingsGroup.entries.filter { it != BackupSettingsGroup.CUSTOM_PROVIDERS || hasCustomProviders },
    playlists = playlists.map { BackupItem(PLAYLIST_KEY + it.id, it.name) } +
        smartPlaylists.map { BackupItem(SMART_KEY + it.id, texts.smart(it.name)) },
    stats = listOf(BackupItem(STATS_KEY, texts.history), BackupItem(USAGE_KEY, texts.usage, texts.usageDetail, optIn = true)),
    info = BackupMetadataField.entries,
    infoOptIn = heavySongInfo,
)

internal fun BackupPreview.toParts(texts: BackupTexts): List<BackupPart> = parts(
    settings = settingsGroups.sorted(),
    playlists = playlists.mapIndexed { index, name -> BackupItem("$PLAYLIST_KEY$index", name) } +
        smartPlaylists.mapIndexed { index, name -> BackupItem("$SMART_KEY$index", texts.smart(name)) },
    stats = if (hasStats) listOf(BackupItem(STATS_KEY, texts.stats)) else emptyList(),
    info = metadataFields.sorted(),
)

private fun parts(
    settings: List<BackupSettingsGroup>,
    playlists: List<BackupItem>,
    stats: List<BackupItem>,
    info: List<BackupMetadataField>,
    infoOptIn: Boolean = false,
): List<BackupPart> = listOf(
    BackupPart(BackupPartKind.SETTINGS, settings.map { BackupItem(SETTINGS_KEY + it.name, it.label, it.description) }),
    BackupPart(BackupPartKind.PLAYLISTS, playlists),
    BackupPart(BackupPartKind.STATS, stats),
    BackupPart(BackupPartKind.SONG_INFO, info.map { BackupItem(INFO_KEY + it.name, it.label, optIn = infoOptIn) }),
).filter { it.items.isNotEmpty() }

internal fun Set<String>.toExportSelection() = BackupExportSelection(
    settingsGroups = names(SETTINGS_KEY).mapTo(LinkedHashSet(), BackupSettingsGroup::valueOf),
    playlistIds = names(PLAYLIST_KEY).mapTo(LinkedHashSet(), String::toLong),
    smartPlaylistIds = names(SMART_KEY).mapTo(LinkedHashSet(), String::toLong),
    includeStats = STATS_KEY in this,
    metadataFields = names(INFO_KEY).mapTo(LinkedHashSet(), BackupMetadataField::valueOf),
    includeTelemetry = USAGE_KEY in this,
)

/** The other way round, for saved state, which holds only plain texts. */
internal fun BackupExportSelection.toKeys(): Set<String> = buildSet {
    settingsGroups.mapTo(this) { SETTINGS_KEY + it.name }
    playlistIds.mapTo(this) { PLAYLIST_KEY + it }
    smartPlaylistIds.mapTo(this) { SMART_KEY + it }
    metadataFields.mapTo(this) { INFO_KEY + it.name }
    if (includeStats) add(STATS_KEY)
    if (includeTelemetry) add(USAGE_KEY)
}

internal fun Set<String>.toImportSelection() = BackupImportSelection(
    names(SETTINGS_KEY).mapTo(LinkedHashSet(), BackupSettingsGroup::valueOf),
    names(PLAYLIST_KEY).mapTo(LinkedHashSet(), String::toInt),
    names(SMART_KEY).mapTo(LinkedHashSet(), String::toInt),
    STATS_KEY in this,
    names(INFO_KEY).mapTo(LinkedHashSet(), BackupMetadataField::valueOf),
)

private fun Set<String>.names(prefix: String): List<String> = filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
