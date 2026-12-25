package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.LocalLicenceDefinitions
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.groupRowShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AiMusicList
import com.tanos.inami.model.InstalledPlugin
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private class DataSourceCredit(
    val name: String,
    val credit: String,
    val url: String,
    val icon: ImageVector,
)

private fun creditIcon(plugin: InstalledPlugin): ImageVector {
    val options = plugin.source?.options.orEmpty()
    return when {
        plugin.source?.translations.orEmpty().isNotEmpty() -> Icons.Rounded.Translate
        options.any { it.name.startsWith("LYRICS_") } -> Icons.Rounded.Lyrics
        options.any { it.name.startsWith("COVERS_") } -> Icons.Rounded.Album
        options.any { it.name.startsWith("TAGS_") } -> Icons.Rounded.Sell
        else -> Icons.Rounded.Image
    }
}

/**
 * The credit each installed source carries, the built-in wording for installed sources from a plugin that predates
 * credits, then the credits of uninstalled sources whose covers, photos or tags are still in the library. Nothing
 * else is credited.
 */
private fun installedCredits(
    credits: SourceCredits,
    buildOptions: Set<MetadataEnricherOption>,
    buildTranslations: Set<TranslationProvider>,
): List<DataSourceCredit> {
    val (credited, uncredited) = credits.installed.partition { it.credit != null }
    val fromPlugins = credited.mapNotNull { plugin ->
        plugin.credit?.let { DataSourceCredit(plugin.name, it.text, it.url, creditIcon(plugin)) }
    }
    val coveredOptions = credited.flatMapTo(HashSet()) { it.source?.options.orEmpty() }
    val coveredTranslations = credited.flatMapTo(HashSet()) { it.source?.translations.orEmpty() }
    val legacyOptions = uncredited.flatMapTo(HashSet()) { it.source?.options.orEmpty() } intersect buildOptions
    val legacyTranslations = uncredited.flatMapTo(HashSet()) { it.source?.translations.orEmpty() } intersect buildTranslations
    val installedIds = credits.installed.mapTo(HashSet()) { it.id }
    val retained = credits.retained.filterNot { it.id in installedIds }.map { kept ->
        DataSourceCredit(kept.name, "${kept.credit.text} · uninstalled, its data is still in your library", kept.credit.url, Icons.Rounded.History)
    }
    return (fromPlugins + dataSourceCredits(legacyOptions - coveredOptions, legacyTranslations - coveredTranslations))
        .distinctBy { it.name } + retained
}

private val aiMusicListCredits = AiMusicList.entries.map { list ->
    DataSourceCredit(list.siteName, "List of artists that publish AI music", list.siteUrl, Icons.Filled.SmartToy)
}

/** Built-in sources and the wording their terms ask for. Sources the build doesn't have are left out. */
private fun dataSourceCredits(
    options: Set<MetadataEnricherOption>,
    translations: Set<TranslationProvider>,
): List<DataSourceCredit> = buildList {
    if (MetadataEnricherOption.TAGS_MUSICBRAINZ in options) {
        add(DataSourceCredit("MusicBrainz", "Artist, album and recording data, CC0", "https://musicbrainz.org", MusicBrainzLogo))
    }
    if (MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE in options) {
        add(DataSourceCredit("Cover Art Archive", "Album covers from MusicBrainz and the Internet Archive", "https://coverartarchive.org", Icons.Rounded.Album))
    }
    if (MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA in options) {
        add(DataSourceCredit("Wikidata", "Artist links, CC0", "https://www.wikidata.org", WikidataLogo))
    }
    if (MetadataEnricherOption.TAGS_DISCOGS in options) {
        add(DataSourceCredit("Discogs", "Data provided by Discogs", "https://www.discogs.com", DiscogsLogo))
    }
    if (MetadataEnricherOption.COVERS_DEEZER in options || MetadataEnricherOption.ARTIST_IMAGES_DEEZER in options) {
        add(DataSourceCredit("Deezer", "Album covers and artist photos", "https://www.deezer.com", DeezerLogo))
    }
    if (MetadataEnricherOption.COVERS_ITUNES in options || MetadataEnricherOption.TAGS_ITUNES in options) {
        add(DataSourceCredit("iTunes Search", "Covers and track details from Apple's catalog", "https://www.apple.com/itunes/", ITunesLogo))
    }
    if (MetadataEnricherOption.LYRICS_LRCLIB in options) {
        add(DataSourceCredit("LRCLIB", "Synced lyrics shared by its community", "https://lrclib.net", Icons.Rounded.Lyrics))
    }
    if (MetadataEnricherOption.LYRICS_VOCADB in options) {
        add(DataSourceCredit("VocaDB", "Lyrics and credits from VocaDB", "https://vocadb.net", Icons.Rounded.Lyrics))
    }
    if (MetadataEnricherOption.LYRICS_UNISON in options) {
        add(DataSourceCredit("Unison", "Synced lyrics submitted by the Better Lyrics community", "https://unison.betterlyrics.org", Icons.Rounded.Lyrics))
    }
    if (TranslationProvider.MYMEMORY in translations) {
        add(DataSourceCredit("MyMemory", "Lyric translations by MyMemory, Translated", "https://mymemory.translated.net", Icons.Rounded.Translate))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DataSourcesSheet(onDismiss: () -> Unit, viewModel: DataSourcesViewModel = hiltViewModel()) {
    val providers = LocalProviders.current
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticController.current
    val sourceCredits by viewModel.credits.collectAsStateWithLifecycle()
    val credits = remember(providers, sourceCredits) {
        installedCredits(sourceCredits, providers.metadataLabels.keys, providers.translationProviders) +
            if (providers.supports(ProviderCapability.SEARCH)) aiMusicListCredits else emptyList()
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Text(stringResource(R.string.settings_data_sources), style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                if (credits.isEmpty()) {
                    stringResource(R.string.settings_no_sources_are_installed_covers_tags)
                } else {
                    stringResource(R.string.settings_covers_tags_lyrics_and_translations_come)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            itemsIndexed(credits, key = { index, credit -> "$index:${credit.name}" }) { index, credit ->
                Surface(
                    onClick = { haptic.quickClick(); uriHandler.openSafely(credit.url) },
                    shape = groupRowShape(index == 0, index == credits.lastIndex),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        SettingsIconTile(
                            credit.icon,
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer,
                            size = 40.dp,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(credit.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                credit.credit,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = stringResource(R.string.settings_open, credit.name),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private class OpenSourceLibrary(
    val name: String,
    val version: String,
    val website: String?,
    val licences: List<Pair<String, String?>>,
)

/** Reads the `aboutlibraries.json` the build generates; the list differs between the play and full builds. */
private fun parseLibraries(text: String): List<OpenSourceLibrary> {
    val root = Json.parseToJsonElement(text).jsonObject
    val licences = root["licenses"]?.jsonObject.orEmpty()
    return root["libraries"]?.jsonArray.orEmpty().mapNotNull { element ->
        val library = element.jsonObject
        val name = library["name"]?.jsonPrimitive?.contentOrNull ?: library["uniqueId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        OpenSourceLibrary(
            name = name,
            version = library["artifactVersion"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            website = library["website"]?.jsonPrimitive?.contentOrNull,
            licences = library["licenses"]?.jsonArray.orEmpty().map { id ->
                val key = id.jsonPrimitive.content
                val licence = licences[key]?.jsonObject
                (licence?.get("name")?.jsonPrimitive?.contentOrNull ?: key) to licence?.get("url")?.jsonPrimitive?.contentOrNull
            },
        )
    }.plus(BundledAssets).sortedBy { it.name.lowercase() }
}

private val Ofl = "SIL Open Font License 1.1" to "https://openfontlicense.org"
private val Cc0 = "CC0 1.0" to "https://creativecommons.org/publicdomain/zero/1.0/"

/** Native code, fonts and sounds shipped inside the APK, which the Gradle library list doesn't see. */
private val BundledAssets = listOf(
    OpenSourceLibrary(
        name = "FFmpeg (audio decoders)",
        version = "",
        website = "https://ffmpeg.org",
        licences = listOf("GNU LGPL 2.1 or later" to "https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html"),
    ),
    OpenSourceLibrary("Figtree font", "", "https://fonts.google.com/specimen/Figtree", listOf(Ofl)),
    OpenSourceLibrary("Google Sans Flex font", "", "https://fonts.google.com/specimen/Google+Sans+Flex", listOf(Ofl)),
    OpenSourceLibrary("Inter font", "", "https://rsms.me/inter", listOf(Ofl)),
    OpenSourceLibrary("Nunito Sans font", "", "https://fonts.google.com/specimen/Nunito+Sans", listOf(Ofl)),
    OpenSourceLibrary("Roboto font", "", "https://fonts.google.com/specimen/Roboto", listOf(Ofl)),
    OpenSourceLibrary(
        name = "Ambience sounds by be-steele, klau78, pblzr, skrafft and speakwithanimals",
        version = "Freesound",
        website = "https://freesound.org",
        licences = listOf(Cc0),
    ),
)

private sealed interface LicencesState {
    data object Loading : LicencesState
    data class Loaded(val libraries: List<OpenSourceLibrary>) : LicencesState
    data object Failed : LicencesState
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun OpenSourceLicencesSheet(onDismiss: () -> Unit) {
    val definitions = LocalLicenceDefinitions.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticController.current
    val state by produceState<LicencesState>(LicencesState.Loading, definitions) {
        value = if (definitions == null) {
            LicencesState.Failed
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.resources.openRawResource(definitions).bufferedReader().use { parseLibraries(it.readText()) }
                }.fold(onSuccess = { LicencesState.Loaded(it) }, onFailure = { LicencesState.Failed })
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Text(stringResource(R.string.settings_open_source_licences), style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                stringResource(R.string.settings_inami_is_gplv3_and_built_on_these),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
        }
        when (val current = state) {
            LicencesState.Loading -> Row(
                Modifier.fillMaxWidth().heightIn(min = 240.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) { LoadingIndicator(Modifier.size(56.dp)) }
            LicencesState.Failed -> Text(
                stringResource(R.string.settings_the_licence_list_couldnt_be_read),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(24.dp),
            )
            is LicencesState.Loaded -> LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                itemsIndexed(current.libraries, key = { index, library -> "$index:${library.name}" }) { index, library ->
                    Surface(
                        onClick = { library.website?.let { haptic.quickClick(); uriHandler.openSafely(it) } },
                        enabled = library.website != null,
                        shape = groupRowShape(index == 0, index == current.libraries.lastIndex),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(library.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Text(
                                    library.version,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (library.licences.isNotEmpty()) {
                                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    library.licences.forEach { (name, url) ->
                                        AssistChip(
                                            onClick = { url?.let { haptic.quickClick(); uriHandler.openSafely(it) } },
                                            label = { Text(name) },
                                            shape = cardShapes.extraLargeIncreased,
                                            colors = AssistChipDefaults.assistChipColors(labelColor = MaterialTheme.colorScheme.primary),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
