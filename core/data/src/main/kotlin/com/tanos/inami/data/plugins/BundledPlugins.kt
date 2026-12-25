package com.tanos.inami.data.plugins

import android.content.Context
import com.tanos.inami.model.PluginIndexEntry
import com.tanos.inami.model.PluginRepositoryIndex
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json

/**
 * The sources and themes that come with Inami, a copy of the play repository made by `tools/bundle_plugins.py`. They
 * keep the list filled, and can be installed, while the server doesn't answer.
 */
@Singleton
internal class BundledPlugins(private val open: (String) -> InputStream) {
    @Inject
    constructor(@ApplicationContext context: Context) : this({ path -> context.assets.open("plugins/$path") })

    val entries: List<PluginIndexEntry> by lazy {
        runCatching {
            val text = open("index.json").use(InputStream::readBytes).decodeToString()
            JSON.decodeFromString<PluginRepositoryIndex>(text).plugins.map(PluginValidation::sanitize)
        }.getOrDefault(emptyList())
    }

    /**
     * One list out of what the [server] offers and what comes with Inami. The server's entry counts, unless this
     * version of Inami can't use it or it is older. What the server doesn't list stays available.
     */
    fun mergedWith(server: List<PluginIndexEntry>?, appVersion: Int): List<PluginIndexEntry> {
        if (server == null) return entries
        val own = entries.associateBy { it.id }
        val listed = server.distinctBy { it.id }.map { theirs ->
            val ours = own[theirs.id] ?: return@map theirs
            val usable = theirs.minAppVersion <= appVersion || ours.minAppVersion > appVersion
            if (theirs.type == ours.type && theirs.version >= ours.version && usable) theirs else ours
        }
        val ids = listed.mapTo(HashSet()) { it.id }
        return listed + entries.filter { it.id !in ids }
    }

    /**
     * What can be installed for [entry] without a connection: the same file or, for something that isn't [installed]
     * yet, an older version that contacts no server [entry] doesn't show.
     */
    fun standIn(entry: PluginIndexEntry, installed: Boolean): PluginIndexEntry? {
        val own = entries.firstOrNull { it.id == entry.id && it.type == entry.type } ?: return null
        if (own.sha256.equals(entry.sha256, ignoreCase = true)) return entry
        return own.takeIf { !installed && it.version <= entry.version && entry.hosts.containsAll(it.hosts) }
    }

    /** The bundled file with this checksum, or null when it doesn't come with Inami. */
    fun file(sha256: String): ByteArray? {
        val entry = entries.firstOrNull { it.sha256.equals(sha256, ignoreCase = true) } ?: return null
        return try {
            open(entry.path).use(InputStream::readBytes).takeIf { PluginValidation.hashMatches(it, sha256) }
        } catch (_: IOException) {
            null
        }
    }

    private companion object {
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
