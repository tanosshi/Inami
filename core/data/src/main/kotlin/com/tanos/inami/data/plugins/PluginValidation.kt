package com.tanos.inami.data.plugins

import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.MetadataPluginDefinition
import com.tanos.inami.model.PluginIndexEntry
import com.tanos.inami.model.ThemePluginDefinition
import java.security.MessageDigest

/** The checks every plugin passes before it is installed; anything that fails is refused, never trimmed. */
internal object PluginValidation {

    fun normalizeRepositoryUrl(raw: String): String? {
        val trimmed = raw.trim().removeSuffix("/index.json").trimEnd('/')
        val url = if ("://" in trimmed) trimmed else "https://$trimmed"
        if (!url.startsWith("https://")) return null
        val host = hostOf(url) ?: return null
        return if (host.contains('.')) url else null
    }

    fun pluginFileUrl(repositoryUrl: String, path: String): String? {
        val clean = path.trim()
        if (clean.isEmpty() || clean.startsWith("/") || "://" in clean || ".." in clean || "\\" in clean) return null
        return "$repositoryUrl/$clean"
    }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun hashMatches(bytes: ByteArray, expected: String): Boolean = sha256(bytes).equals(expected.trim(), ignoreCase = true)

    /** The host of an `https://` URL, or null when it is missing or built from a template variable. */
    fun hostOf(url: String): String? {
        if (!url.startsWith("https://")) return null
        val host = url.removePrefix("https://").substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfterLast('@').substringBefore(':').lowercase()
        if (host.isBlank() || '{' in host || '}' in host) return null
        return host
    }

    fun checkMetadata(definition: MetadataPluginDefinition, entry: PluginIndexEntry): String? {
        if (definition.id != entry.id) return "The plugin file doesn't match its listing"
        val host = hostOf(definition.urlTemplate) ?: return "The plugin's address must be a fixed https:// host"
        val allowed = entry.hosts.map(String::lowercase)
        if (host !in allowed) return "The plugin contacts $host, which its listing doesn't declare"
        if (definition.headers.keys.any { it.equals("Host", ignoreCase = true) }) return "The plugin overrides the Host header"
        return null
    }

    fun checkTheme(definition: ThemePluginDefinition, entry: PluginIndexEntry): String? {
        if (definition.id != entry.id) return "The plugin file doesn't match its listing"
        if (parseColor(definition.seedColor) == null) return "The theme's colour isn't a #RRGGBB value"
        if (definition.cornerRadiusDp != null && definition.cornerRadiusDp !in 0..48) return "The theme's corner radius is out of range"
        return null
    }

    fun parseColor(value: String): Long? {
        val hex = value.trim().removePrefix("#")
        if (hex.length != 6 || !hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        return 0xFF000000L or hex.toLong(16)
    }

    fun toProvider(definition: MetadataPluginDefinition, targetId: String, enabled: Boolean): CustomMetadataProvider =
        CustomMetadataProvider(
            id = targetId,
            name = definition.name,
            category = definition.category,
            urlTemplate = definition.urlTemplate,
            method = definition.method,
            responseFormat = definition.responseFormat,
            requestBodyTemplate = definition.requestBodyTemplate,
            headers = definition.headers,
            rootPath = definition.rootPath,
            mappings = definition.mappings,
            mappingAttributes = definition.mappingAttributes,
            enabled = enabled,
        )
}
