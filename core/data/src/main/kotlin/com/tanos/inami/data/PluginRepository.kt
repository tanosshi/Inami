package com.tanos.inami.data

import com.tanos.inami.model.InstalledPlugin
import com.tanos.inami.model.PluginIndexEntry
import com.tanos.inami.model.PluginRepositorySource
import com.tanos.inami.model.RetainedCredit
import android.net.Uri
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Where plugins come from. Play: one fixed repository holding only sources that are safe to ship. Full: the full
 * repository pre-added (removable), plus any repository or single plugin link the user adds.
 */
data class PluginPolicy(
    val defaultRepository: PluginRepositorySource,
    val customRepositories: Boolean,
    /** Where [defaultRepository] was before; what is saved under these addresses moves along. */
    val formerDefaultUrls: Set<String> = emptySet(),
)

data class AvailablePlugin(
    val repository: PluginRepositorySource,
    val entry: PluginIndexEntry,
    val installed: InstalledPlugin?,
    /** False when the plugin needs a newer Inami than this one. */
    val compatible: Boolean,
    /** Comes with Inami, so it can be added without a connection. */
    val inApp: Boolean = false,
) {
    /** Servers the listed version contacts that the installed one doesn't. */
    val newHosts: List<String> get() = if (installed == null) emptyList() else entry.hosts - installed.hosts.toSet()

    /** A server can also move without a new version of the file; the installed plugin then needs the new address. */
    val updatable: Boolean
        get() = installed != null && entry.type == installed.type &&
            (entry.version > installed.version || entry.version == installed.version && newHosts.isNotEmpty())

    /** Added from a direct link to its file instead of from a repository's index. */
    val fromLink: Boolean get() = entry.path.isEmpty()
}

data class RepositoryState(
    val source: PluginRepositorySource,
    val loading: Boolean = false,
    /** Why the last refresh failed, as a sentence for people. Stays while the next one is [loading]. */
    val error: String? = null,
    val plugins: List<AvailablePlugin> = emptyList(),
    /** The server didn't answer and has never answered before: [plugins] are the ones that come with Inami. */
    val fromApp: Boolean = false,
)

data class PluginCatalog(
    val repositories: List<RepositoryState> = emptyList(),
    val installed: List<InstalledPlugin> = emptyList(),
    /** Credits of uninstalled sources whose data is still in the library. */
    val retainedCredits: List<RetainedCredit> = emptyList(),
) {
    val updates: List<AvailablePlugin> get() = repositories.flatMap { it.plugins }.filter { it.updatable && it.compatible }

    /** Plugins installed from a direct link; no repository lists them. */
    val fromLinks: List<InstalledPlugin>
        get() = repositories.mapTo(hashSetOf()) { it.source.url }.let { urls -> installed.filterNot { it.repositoryUrl in urls } }
}

/** Installs plugin data (sources, metadata providers and themes) from plugin repositories. Never downloads code. */
interface PluginRepository {
    val catalog: StateFlow<PluginCatalog>

    /** False in the play build: it only uses its fixed repository. */
    val canAddRepositories: Boolean

    /** Fetches every repository's index. [catalog] shows what is known already right away. */
    suspend fun refresh()

    /** Like [refresh], but only when the lists are old, and waits only for a repository that has nothing to show yet. */
    suspend fun refreshIfNeeded()

    /** Fills [catalog] from storage and from what comes with Inami, without touching the network. */
    suspend fun loadInstalled()

    suspend fun addRepository(url: String): Result<PluginRepositorySource>

    suspend fun removeRepository(source: PluginRepositorySource)

    /** Downloads one plugin file from [url] and describes it, ready to confirm with [install]. */
    suspend fun previewLink(url: String): Result<AvailablePlugin>

    /**
     * Checks the hash and allowed hosts, then installs or updates. Finishes even when the caller goes away. Every
     * failure of this interface carries a sentence for people as its message.
     */
    suspend fun install(plugin: AvailablePlugin): Result<InstalledPlugin>

    suspend fun uninstall(installed: InstalledPlugin)

    suspend fun applyTheme(installed: InstalledPlugin)
}

/** Repository links opened from outside the app (an inami.app link or a scanned code), waiting for the Plugins screen. */
@Singleton
class PluginLinkInbox @Inject constructor() {
    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending

    fun offer(repositoryUrl: String) {
        _pending.value = repositoryUrl
    }

    fun consume() {
        _pending.value = null
    }

    companion object {
        const val ACTION_OPEN_PLUGINS = "com.tanos.inami.action.OPEN_PLUGINS"

        /** The repository in `https://inami.app/add-repo?url=…`, or null for any other link. */
        fun repositoryUrlFrom(link: Uri?): String? {
            if (link == null || link.scheme != "https") return null
            if (link.host != "inami.app" || link.path?.trimEnd('/') != "/add-repo") return null
            return link.getQueryParameter("url")?.takeIf { it.startsWith("https://") }
        }
    }
}
