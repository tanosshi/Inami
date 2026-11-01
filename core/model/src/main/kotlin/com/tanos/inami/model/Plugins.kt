package com.tanos.inami.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Plugins are data, never code: a metadata plugin is a URL template with JSON paths or HTML selectors, a theme
 * plugin is a set of colours. Nothing in them can run, so they stay inside what an app store allows.
 */
@Serializable
enum class PluginType {
    @SerialName("metadata") METADATA,
    @SerialName("theme") THEME,
    @SerialName("source") SOURCE,
}

/** `index.json` at the root of a plugin repository. */
@Serializable
data class PluginRepositoryIndex(
    val name: String,
    val formatVersion: Int,
    val plugins: List<PluginIndexEntry>,
)

@Serializable
data class PluginIndexEntry(
    val id: String,
    val type: PluginType,
    val name: String,
    val description: String = "",
    val version: Int,
    val minAppVersion: Int = 1,
    /** Every host the plugin may contact; shown before install and enforced against its URLs. */
    val hosts: List<String> = emptyList(),
    val sha256: String,
    /** Plugin file relative to the repository root. */
    val path: String,
    val author: String = "",
    val license: String = "",
    /** The wording the source's terms ask for; shown under Data sources while it is installed. */
    val credit: PluginCredit? = null,
)

@Serializable
data class PluginCredit(val text: String, val url: String)

/** The credit of a source plugin that was uninstalled while its data stayed in the library. */
@Serializable
data class RetainedCredit(val id: String, val name: String, val credit: PluginCredit)

@Serializable
data class MetadataPluginDefinition(
    val id: String,
    val name: String,
    val category: CustomProviderCategory,
    val urlTemplate: String,
    val method: CustomProviderHttpMethod = CustomProviderHttpMethod.GET,
    val responseFormat: CustomProviderResponseFormat = CustomProviderResponseFormat.JSON,
    val requestBodyTemplate: String = "",
    val headers: Map<String, String> = emptyMap(),
    val rootPath: String = "",
    val mappings: Map<String, String> = emptyMap(),
    val mappingAttributes: Map<String, String> = emptyMap(),
    /** Shown next to the source, e.g. the wording a service's terms ask for. */
    val attribution: String = "",
)

@Serializable
data class ThemePluginDefinition(
    val id: String,
    val name: String,
    /** `#RRGGBB` seed the dynamic palette is built from. */
    val seedColor: String,
    val amoledDark: Boolean = false,
    val cornerRadiusDp: Int? = null,
)

/**
 * Switches on sources that are already part of the app, by name: enricher options and translation engines. It
 * carries no URLs and no code, so a build can only ever turn on what it was shipped with.
 */
@Serializable
data class SourcePluginDefinition(
    val id: String,
    val name: String,
    val options: List<MetadataEnricherOption> = emptyList(),
    val translations: List<TranslationProvider> = emptyList(),
)

/** Every source the installed source plugins switched on; nothing else may enrich, translate or fetch lyrics. */
@Serializable
data class InstalledSources(
    val options: Set<MetadataEnricherOption> = emptySet(),
    val translations: Set<TranslationProvider> = emptySet(),
)

@Serializable
data class PluginRepositorySource(
    val url: String,
    val name: String,
)

@Serializable
data class InstalledPlugin(
    val repositoryUrl: String,
    val id: String,
    val type: PluginType,
    val name: String,
    val version: Int,
    val hosts: List<String>,
    val sha256: String,
    /** The id of the custom provider (metadata) or the stored theme (theme) this plugin became. */
    val targetId: String,
    val theme: ThemePluginDefinition? = null,
    val source: SourcePluginDefinition? = null,
    val credit: PluginCredit? = null,
)
