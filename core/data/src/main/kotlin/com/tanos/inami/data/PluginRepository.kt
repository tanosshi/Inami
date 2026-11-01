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
)

data class AvailablePlugin(
    val repository: PluginRepositorySource,
    val entry: PluginIndexEntry,
    val installed: InstalledPlugin?,
    /** False when the plugin needs a newer Inami than this one. */
    val compatible: Boolean,
) {
    val updatable: Boolean get() = installed != null && entry.version > installed.version

    /** Added from a direct link to its file instead of from a repository's index. */
    val fromLink: Boolean get() = entry.path.isEmpty()
}

data class RepositoryState(
    val source: PluginRepositorySource,
    val loading: Boolean = false,
    val error: String? = null,
    val plugins: List<AvailablePlugin> = emptyList(),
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

    /** Loads saved state and fetches every repository's index. */
    suspend fun refresh()

    /** Reads the installed plugins from storage without touching the network, so [catalog] lists them. */
    suspend fun loadInstalled()

    suspend fun addRepository(url: String): Result<PluginRepositorySource>

    suspend fun removeRepository(source: PluginRepositorySource)

    /** Downloads one plugin file from [url] and describes it, ready to confirm with [install]. */
    suspend fun previewLink(url: String): Result<AvailablePlugin>

    /** Downloads, checks the hash and allowed hosts, then installs or updates. */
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
