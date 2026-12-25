package com.tanos.inami.data.health

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.UserMessages
import com.tanos.inami.model.InstalledPlugin
import com.tanos.inami.model.InstalledSources
import com.tanos.inami.model.PluginType
import com.tanos.inami.model.SourceKind
import com.tanos.inami.network.http.ConnectivityMonitor
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** One source a person can pick for a [SourceKind], whether it is installed yet or not. */
data class SourceChoice(
    val id: String,
    val name: String,
    val description: String,
    /** Every server the source contacts; shown before it is added. */
    val hosts: List<String>,
    val recommended: Boolean,
    /** YouTube has rules of its own, so the person hears about them first. */
    val contactsYouTube: Boolean,
    internal val installed: InstalledPlugin?,
    internal val available: AvailablePlugin?,
) {
    val isInstalled: Boolean get() = installed != null

    /** False for what is installed already or comes with Inami. */
    val needsInternet: Boolean get() = installed == null && available?.inApp != true
}

/** Finds the sources a feature can use and switches the picked ones on, installing them first where needed. */
@Singleton
class SourceSetup @Inject constructor(
    private val plugins: PluginRepository,
    private val settings: SettingsRepository,
    private val messages: UserMessages,
    private val connectivity: ConnectivityMonitor,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    val online: StateFlow<Boolean> get() = connectivity.isConnected

    private val waiting = ConcurrentHashMap<SourceKind, Job>()

    suspend fun choices(kind: SourceKind): Result<List<SourceChoice>> {
        plugins.loadInstalled()
        // What comes with Inami is there at once; a server that has never answered gets a moment to add to it.
        withTimeoutOrNull(FIRST_LIST_MS) { plugins.refreshIfNeeded() }
        val catalog = plugins.catalog.value
        val installed = catalog.installed.filter { it.provides(kind) }
        val listed = catalog.repositories.flatMap { it.plugins }
            .filter { it.compatible && it.entry.type == PluginType.SOURCE && it.lists(kind) }
            .distinctBy { it.entry.id }
        val choices = listed.map { plugin ->
            choice(kind, plugin.entry.id, plugin.entry.name, plugin.entry.description, plugin.entry.hosts, plugin.installed, plugin)
        } + installed.filter { own -> listed.none { it.entry.id == own.id } }
            .map { own -> choice(kind, own.id, own.name, "", own.hosts, own, null) }
        if (choices.isEmpty()) {
            val reason = catalog.repositories.firstNotNullOfOrNull { it.error }
            return Result.failure(UserFacingException(reason ?: "This version of Inami has no sources for this"))
        }
        return Result.success(choices.sortedByDescending { it.recommended })
    }

    /** Fails only when none of [picked] could be switched on; the message says why. */
    suspend fun enable(kind: SourceKind, picked: List<SourceChoice>): Result<Unit> {
        var lastError: Throwable? = null
        val failed = mutableListOf<String>()
        val ready = picked.mapNotNull { choice ->
            // One at a time: installs rewrite shared state.
            val installed = choice.installed ?: choice.available?.let { plugin ->
                plugins.install(plugin).onFailure { lastError = it }.getOrNull()
            }
            if (installed == null) failed += choice.name
            installed?.let { choice to it }
        }
        if (ready.isEmpty()) {
            return Result.failure(UserFacingException(lastError?.message ?: "Couldn't add ${failed.joinToString()}"))
        }
        settings.enableSources(
            InstalledSources(
                options = ready.flatMapTo(mutableSetOf()) { (_, plugin) -> plugin.source?.options.orEmpty().filter(kind::covers) },
                translations = if (kind == SourceKind.TRANSLATION) {
                    ready.flatMapTo(mutableSetOf()) { (_, plugin) -> plugin.source?.translations.orEmpty() }
                } else {
                    emptySet()
                },
            ),
        )
        if (failed.isNotEmpty()) messages.show("Couldn't add ${failed.joinToString()}")
        return Result.success(Unit)
    }

    /** For a phone without a connection: adds [picked] as soon as it is back, while Inami runs. */
    fun enableWhenOnline(kind: SourceKind, picked: List<SourceChoice>) {
        waiting.remove(kind)?.cancel()
        waiting[kind] = scope.launch {
            connectivity.isConnected.first { it }
            enable(kind, picked).fold(
                onSuccess = { messages.show("Added ${picked.joinToString { it.name }}") },
                onFailure = { messages.show(it.message ?: "Couldn't add the sources") },
            )
        }
    }

    private fun choice(
        kind: SourceKind,
        id: String,
        name: String,
        description: String,
        hosts: List<String>,
        installed: InstalledPlugin?,
        available: AvailablePlugin?,
    ) = SourceChoice(
        id = id,
        name = if (kind == SourceKind.COMMENTS) name.removeSuffix(" comments") else name,
        description = description,
        hosts = hosts,
        recommended = id in RECOMMENDED.getValue(kind),
        contactsYouTube = id == YOUTUBE_COMMENTS,
        installed = installed,
        available = available,
    )

    private fun InstalledPlugin.provides(kind: SourceKind): Boolean {
        val source = source ?: return false
        return if (kind == SourceKind.TRANSLATION) source.translations.isNotEmpty() else source.options.any(kind::covers)
    }

    private fun AvailablePlugin.lists(kind: SourceKind): Boolean =
        installed?.provides(kind) ?: (entry.tags.any { it in TAGS.getValue(kind) } || entry.id in KNOWN.getValue(kind))

    private companion object {
        const val FIRST_LIST_MS = 6_000L

        val TAGS = mapOf(
            SourceKind.COMMENTS to setOf("Comments"),
            SourceKind.LYRICS to setOf("Lyrics"),
            SourceKind.SONG_INFO to setOf("Tags", "Covers", "Artist photos"),
            SourceKind.TRANSLATION to setOf("Translation"),
        )

        /** For repositories whose index has no tags. */
        val KNOWN = mapOf(
            SourceKind.COMMENTS to setOf("youtube-music-comments", "soundcloud-comments", "lastfm-comments"),
            SourceKind.LYRICS to setOf("lrclib", "vocadb", "unison", "netease", "qq-music", "better-lyrics", "lyrics-plus", "genius"),
            SourceKind.SONG_INFO to setOf(
                "musicbrainz", "cover-art-archive", "deezer", "wikimedia", "lastfm-tags", "itunes", "discogs", "bandcamp",
            ),
            SourceKind.TRANSLATION to setOf("mymemory", "google-translate"),
        )

        /** Free services without an account that complement each other. Comments have none: that is a matter of taste. */
        val RECOMMENDED = mapOf(
            SourceKind.COMMENTS to emptySet(),
            SourceKind.LYRICS to setOf("lrclib", "better-lyrics", "lyrics-plus"),
            SourceKind.SONG_INFO to setOf("musicbrainz", "cover-art-archive", "deezer", "wikimedia", "lastfm-tags"),
            SourceKind.TRANSLATION to setOf("mymemory"),
        )

        const val YOUTUBE_COMMENTS = "youtube-music-comments"
    }
}
