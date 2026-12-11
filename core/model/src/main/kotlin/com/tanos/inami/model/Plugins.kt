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
    val path: String,
    val author: String = "",
    val license: String = "",
    val credit: PluginCredit? = null,
    val icon: String = "",
    val accent: String = "",
    /** `YYYY-MM-DD` of the last change to the plugin file; shown instead of the bare version number. */
    val updated: String = "",
    val tags: List<String> = emptyList(),
)

@Serializable
data class PluginCredit(val text: String, val url: String)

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
    val attribution: String = "",
)

@Serializable
data class ThemePluginDefinition(
    val id: String,
    val name: String,
    val seedColor: String,
    val amoledDark: Boolean = false,
    val cornerRadiusDp: Int? = null,
)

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
    val targetId: String,
    val theme: ThemePluginDefinition? = null,
    val source: SourcePluginDefinition? = null,
    val credit: PluginCredit? = null,
    val icon: String = "",
    val accent: String = "",
    val updated: String = "",
    val tags: List<String> = emptyList(),
)
