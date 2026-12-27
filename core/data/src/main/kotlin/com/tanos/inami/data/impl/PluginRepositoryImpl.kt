package com.tanos.inami.data.impl

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.data.AtomicFiles
import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.data.PluginCatalog
import com.tanos.inami.data.PluginPolicy
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.data.RepositoryState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.sources.MetadataExtensions
import com.tanos.inami.data.plugins.BundledPlugins
import com.tanos.inami.data.plugins.PluginProblems
import com.tanos.inami.data.plugins.PluginProblems.Asked
import com.tanos.inami.data.plugins.PluginValidation
import com.tanos.inami.data.plugins.UnexpectedAnswer
import com.tanos.inami.model.InstalledPlugin
import com.tanos.inami.model.InstalledSources
import com.tanos.inami.model.MetadataPluginDefinition
import com.tanos.inami.model.PluginIndexEntry
import com.tanos.inami.model.PluginRepositoryIndex
import com.tanos.inami.model.PluginRepositorySource
import com.tanos.inami.model.PluginType
import com.tanos.inami.model.RetainedCredit
import com.tanos.inami.model.SourcePluginDefinition
import com.tanos.inami.model.ThemePluginDefinition
import com.tanos.inami.network.http.ConnectivityMonitor
import com.tanos.inami.network.http.NetworkAccessPolicy
import com.tanos.inami.network.http.askedByPerson
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
internal class PluginRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    okHttpClient: OkHttpClient,
    private val settingsRepository: SettingsRepository,
    private val policy: PluginPolicy,
    private val extensions: MetadataExtensions,
    private val bundled: BundledPlugins,
    private val connectivity: ConnectivityMonitor,
    private val networkAccess: NetworkAccessPolicy,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope private val scope: CoroutineScope,
) : PluginRepository {
    private val stateFile get() = File(context.filesDir, "plugins/state.json")
    private val indexCacheFile get() = File(context.filesDir, "plugins/index-cache.json")
    private val stateJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // Plugin files are decoded strictly: an unknown field is refused instead of silently dropped.
    private val strictJson = Json { ignoreUnknownKeys = false }
    private val lenientJson = Json { ignoreUnknownKeys = true }

    // Someone is looking at a spinner while these files load, and there is a copy to fall back on.
    private val client by lazy { okHttpClient.newBuilder().callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS).build() }

    /** Guards [loaded], [stored], [indexes], [refreshes] and every write to [_catalog]. */
    private val mutex = Mutex()
    private var loaded = false
    private var stored = StoredPlugins()
    private val indexes = HashMap<String, PluginRepositoryIndex>()
    private val refreshes = HashMap<String, Refresh>()

    private val refreshing = SingleFlight<Unit>()
    private val installing = SingleFlight<Result<InstalledPlugin>>()

    private val _catalog = MutableStateFlow(PluginCatalog())
    override val catalog: StateFlow<PluginCatalog> = _catalog.asStateFlow()

    override val canAddRepositories: Boolean get() = policy.customRepositories

    override suspend fun loadInstalled() = withContext(ioDispatcher) { mutex.withLock { ensureLoaded() } }

    override suspend fun refresh() {
        refreshing.join("") { loadIndexes() }.await()
    }

    override suspend fun refreshIfNeeded() {
        val now = SystemClock.elapsedRealtime()
        val (outdated, nothingToShow) = withContext(ioDispatcher) {
            mutex.withLock {
                ensureLoaded()
                val old = sources().filter { source -> refreshes[source.url]?.isRecent(now) != true }
                old.isNotEmpty() to old.any { it.url !in indexes }
            }
        }
        if (!outdated) return
        val refresh = refreshing.join("") { loadIndexes() }
        if (nothingToShow) refresh.await()
    }

    private suspend fun loadIndexes() {
        val sources = mutex.withLock {
            ensureLoaded()
            sources().also { all ->
                all.forEach { refreshes[it.url] = (refreshes[it.url] ?: Refresh()).copy(loading = true) }
                publish()
            }
        }
        coroutineScope {
            sources.forEach { source ->
                launch {
                    val result = fetchIndex(source, if (isOfficial(source)) Asked.SOURCE_LIST else Asked.REPOSITORY)
                    mutex.withLock { onIndexAnswer(source, result) }
                }
            }
        }
        mutex.withLock { saveIndexCache() }
    }

    private fun onIndexAnswer(source: PluginRepositorySource, result: Result<PluginRepositoryIndex>) {
        if (sources().none { it.url == source.url }) {
            refreshes.remove(source.url)
            return
        }
        result.onSuccess { index -> indexes[source.url] = index }
        refreshes[source.url] = Refresh(error = result.exceptionOrNull()?.message, answeredAt = SystemClock.elapsedRealtime())
        publish()
    }

    override suspend fun addRepository(url: String): Result<PluginRepositorySource> = withContext(ioDispatcher) {
        explained(Asked.NEW_REPOSITORY) {
            if (!policy.customRepositories) refuse(PluginProblems.OWN_LIST_ONLY)
            val normalized = PluginValidation.normalizeRepositoryUrl(url) ?: refuse("Enter an address that starts with https://")
            mutex.withLock {
                ensureLoaded()
                if (sources().any { it.url == normalized }) refuse("That repository is already in your list.")
            }
            val provisional = PluginRepositorySource(url = normalized, name = normalized.removePrefix("https://"))
            val index = fetchIndex(provisional, Asked.NEW_REPOSITORY).getOrThrow()
            val source = provisional.copy(name = index.name.ifBlank { provisional.name })
            mutex.withLock {
                indexes[source.url] = index
                refreshes[source.url] = Refresh(answeredAt = SystemClock.elapsedRealtime())
                stored = stored.copy(repositories = stored.repositories.filterNot { it.url == source.url } + source)
                save()
                saveIndexCache()
                publish()
            }
            source
        }
    }

    override suspend fun removeRepository(source: PluginRepositorySource) = withContext(ioDispatcher) {
        if (!policy.customRepositories) return@withContext
        mutex.withLock {
            ensureLoaded()
            stored = stored.copy(repositories = stored.repositories.filterNot { it.url == source.url })
            save()
            indexes.remove(source.url)
            refreshes.remove(source.url)
            saveIndexCache()
            publish()
        }
    }

    override suspend fun previewLink(url: String): Result<AvailablePlugin> = withContext(ioDispatcher) {
        explained(Asked.PLUGIN_FILE) {
            if (!policy.customRepositories) refuse(PluginProblems.OWN_LIST_ONLY)
            val fileUrl = url.trim()
            val host = PluginValidation.hostOf(fileUrl) ?: refuse("Enter an address that starts with https://")
            val bytes = download(fileUrl, MAX_PLUGIN_BYTES)
            val text = bytes.decodeToString()
            val fields = runCatching { lenientJson.parseToJsonElement(text).jsonObject }.getOrNull() ?: refuse(PluginProblems.NO_PLUGIN)
            val (type, id, name, hosts, accent) = describeLinked(fields, text)
            val entry = PluginIndexEntry(
                id = id,
                type = type,
                name = name,
                description = "From $host",
                version = 1,
                hosts = hosts,
                sha256 = PluginValidation.sha256(bytes),
                path = "",
                accent = accent,
            )
            val installed = mutex.withLock {
                ensureLoaded()
                installedCopy(fileUrl, id)
            }
            AvailablePlugin(PluginRepositorySource(fileUrl, name), entry, installed, compatible = true)
        }
    }

    override suspend fun install(plugin: AvailablePlugin): Result<InstalledPlugin> =
        installing.join("${plugin.repository.url} ${plugin.entry.id}") {
            explained(Asked.PLUGIN_FILE) {
                if (!plugin.compatible) refuse(PluginProblems.NEEDS_UPDATE)
                if (plugin.fromLink && !policy.customRepositories) refuse(PluginProblems.OWN_LIST_ONLY)
                val (entry, bytes) = fileFor(plugin)
                mutex.withLock {
                    ensureLoaded()
                    putInstalled(plugin.repository, entry, bytes.decodeToString())
                }
            }
        }.await()

    /** The settings follow first: Inami can stop at any moment, and [ensureLoaded] takes back what has no plugin. */
    private suspend fun putInstalled(source: PluginRepositorySource, entry: PluginIndexEntry, text: String): InstalledPlugin {
        val previous = installedCopy(source.url, entry.id)
        if (previous != null) {
            if (previous.type != entry.type) refuse(PluginProblems.OTHER_KIND)
            if (previous.version > entry.version) return previous
        }
        val metadata = if (entry.type == PluginType.METADATA) readMetadata(entry, text) else null
        val installed = InstalledPlugin(
            repositoryUrl = source.url,
            id = entry.id,
            type = entry.type,
            name = entry.name,
            version = entry.version,
            hosts = entry.hosts,
            sha256 = entry.sha256,
            targetId = if (metadata == null) entry.id else "plugin:${source.url.removePrefix("https://")}:${entry.id}",
            theme = if (entry.type == PluginType.THEME) readTheme(entry, text) else null,
            source = if (entry.type == PluginType.SOURCE) readSource(entry, text) else null,
            credit = entry.credit,
            icon = entry.icon,
            accent = entry.accent,
            updated = entry.updated,
            tags = entry.tags,
        )
        val all = stored.installed.filterNot { it.isSameAs(installed) } + installed
        metadata?.let { definition ->
            settingsRepository.updateCustomMetadataProviders { providers ->
                val enabled = providers.firstOrNull { it.id == installed.targetId }?.enabled ?: true
                providers.filterNot { it.id == installed.targetId } +
                    PluginValidation.toProvider(definition, installed.targetId, enabled)
            }
        }
        installed.source?.let { definition ->
            settingsRepository.applyInstalledSources(
                installed = sourcesOf(all),
                added = InstalledSources(definition.options.toSet(), definition.translations.toSet()),
            )
        }
        stored = stored.copy(installed = all, retainedCredits = stored.retainedCredits.filterNot { it.id == installed.id })
        save()
        publish()
        return installed
    }

    override suspend fun uninstall(installed: InstalledPlugin) = scope.async(ioDispatcher) {
        mutex.withLock {
            ensureLoaded()
            if (installed.type == PluginType.METADATA) {
                settingsRepository.updateCustomMetadataProviders { providers -> providers.filterNot { it.id == installed.targetId } }
            }
            val retained = installed.credit?.takeIf { installed.type == PluginType.SOURCE }
                ?.let { RetainedCredit(installed.id, installed.name, it) }
            stored = stored.copy(
                installed = stored.installed.filterNot { it.isSameAs(installed) },
                retainedCredits = stored.retainedCredits.filterNot { it.id == installed.id } + listOfNotNull(retained),
            )
            save()
            if (installed.type == PluginType.SOURCE) {
                settingsRepository.applyInstalledSources(installed = sourcesOf(stored.installed), added = InstalledSources())
            }
            publish()
        }
    }.await()

    override suspend fun applyTheme(installed: InstalledPlugin) {
        val theme = installed.theme ?: return
        val color = PluginValidation.parseColor(theme.seedColor) ?: return
        settingsRepository.setAccent(preset = null, seed = color)
        settingsRepository.setAmoledDark(theme.amoledDark)
        theme.cornerRadiusDp?.let { settingsRepository.setCornerRadiusDp(it) }
    }

    /** The file to install and the entry it belongs to: from Inami itself when it is there, else from the server. */
    private suspend fun fileFor(plugin: AvailablePlugin): Pair<PluginIndexEntry, ByteArray> {
        val entry = plugin.entry
        val standIn = if (isOfficial(plugin.repository)) bundled.standIn(entry, installed = plugin.installed != null) else null
        val standInFile = standIn?.let { bundled.file(it.sha256) }
        if (standIn === entry && standInFile != null) return entry to standInFile
        val url = if (plugin.fromLink) {
            plugin.repository.url
        } else {
            PluginValidation.pluginFileUrl(plugin.repository.url, entry.path) ?: refuse(PluginProblems.UNREADABLE)
        }
        return try {
            val bytes = download(url, MAX_PLUGIN_BYTES)
            when {
                PluginValidation.hashMatches(bytes, entry.sha256) -> entry to bytes
                plugin.fromLink -> refuse(PluginProblems.LINK_CHANGED)
                else -> (relisted(plugin, bytes) ?: refuse(PluginProblems.CHANGED)) to bytes
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (standIn == null || standInFile == null) throw error
            Log.w(TAG, "Installing the ${standIn.id} that comes with Inami instead", error)
            standIn to standInFile
        }
    }

    /** The list on screen can be older than the file: finds the entry [bytes] belong to, if it asks for nothing new. */
    private suspend fun relisted(plugin: AvailablePlugin, bytes: ByteArray): PluginIndexEntry? {
        val index = fetchIndex(plugin.repository, Asked.PLUGIN_FILE).getOrNull() ?: return null
        val shown = plugin.entry
        val entry = index.plugins.firstOrNull { it.id == shown.id } ?: return null
        val sameTerms = entry.type == shown.type && entry.version >= shown.version && shown.hosts.containsAll(entry.hosts) &&
            entry.minAppVersion <= InamiConstants.APP_VERSION_CODE
        if (!sameTerms || !PluginValidation.hashMatches(bytes, entry.sha256)) return null
        mutex.withLock { onIndexAnswer(plugin.repository, Result.success(index)) }
        return entry
    }

    private fun readMetadata(entry: PluginIndexEntry, text: String): MetadataPluginDefinition {
        val definition = decode<MetadataPluginDefinition>(text)
        PluginValidation.checkMetadata(definition, entry)?.let { refuse(it) }
        return definition
    }

    private fun readTheme(entry: PluginIndexEntry, text: String): ThemePluginDefinition {
        val definition = decode<ThemePluginDefinition>(text)
        PluginValidation.checkTheme(definition, entry)?.let { refuse(it) }
        return definition
    }

    private fun readSource(entry: PluginIndexEntry, text: String): SourcePluginDefinition {
        val definition = decodeSource(text)
        if (definition.id != entry.id) refuse(PluginProblems.CHANGED)
        val known = extensions.availableOptions.containsAll(definition.options) &&
            extensions.availableTranslations.containsAll(definition.translations)
        if (!known || definition.options.isEmpty() && definition.translations.isEmpty()) refuse(PluginProblems.NOT_IN_THIS_VERSION)
        return definition
    }

    private fun decodeSource(text: String): SourcePluginDefinition = try {
        strictJson.decodeFromString<SourcePluginDefinition>(text)
    } catch (error: SerializationException) {
        refuse(PluginProblems.NEEDS_UPDATE, error)
    }

    private fun sourcesOf(installed: List<InstalledPlugin>): InstalledSources {
        val sources = installed.mapNotNull { it.source }
        return InstalledSources(
            options = sources.flatMapTo(hashSetOf()) { it.options },
            translations = sources.flatMapTo(hashSetOf()) { it.translations },
        )
    }

    private data class LinkedPlugin(
        val type: PluginType,
        val id: String,
        val name: String,
        val hosts: List<String>,
        val accent: String = "",
    )

    private fun describeLinked(fields: JsonObject, text: String): LinkedPlugin = when {
        "urlTemplate" in fields -> {
            val definition = decode<MetadataPluginDefinition>(text)
            val host = PluginValidation.hostOf(definition.urlTemplate) ?: refuse(PluginProblems.OTHER_SERVER)
            LinkedPlugin(PluginType.METADATA, definition.id, definition.name, listOf(host))
        }
        "seedColor" in fields -> {
            val definition = decode<ThemePluginDefinition>(text)
            val accent = definition.seedColor.takeIf { PluginValidation.parseColor(it) != null }.orEmpty()
            LinkedPlugin(PluginType.THEME, definition.id, definition.name, emptyList(), accent)
        }
        "options" in fields || "translations" in fields -> {
            val definition = decodeSource(text)
            LinkedPlugin(PluginType.SOURCE, definition.id, definition.name, emptyList())
        }
        else -> refuse(PluginProblems.NO_PLUGIN)
    }

    private inline fun <reified T> decode(text: String): T = try {
        strictJson.decodeFromString<T>(text)
    } catch (error: SerializationException) {
        refuse(PluginProblems.UNREADABLE, error)
    }

    private suspend fun fetchIndex(source: PluginRepositorySource, asked: Asked): Result<PluginRepositoryIndex> = explained(asked) {
        val bytes = download("${source.url}/index.json", MAX_INDEX_BYTES)
        val index = lenientJson.decodeFromString<PluginRepositoryIndex>(bytes.decodeToString())
        if (index.formatVersion > SUPPORTED_FORMAT) refuse(PluginProblems.NEEDS_UPDATE)
        index.copy(plugins = index.plugins.map(PluginValidation::sanitize))
    }

    private fun download(url: String, limit: Long): ByteArray {
        networkAccess.requireOnline()
        val request = Request.Builder().url(url).askedByPerson().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw UnexpectedAnswer(response.code)
            val buffer = ByteArrayOutputStream()
            val body = response.body ?: throw IOException("Nothing sent")
            body.byteStream().use { stream ->
                val chunk = ByteArray(16 * 1024)
                while (true) {
                    val n = stream.read(chunk)
                    if (n < 0) break
                    buffer.write(chunk, 0, n)
                    if (buffer.size() > limit) throw IOException("Larger than $limit bytes")
                }
            }
            return buffer.toByteArray()
        }
    }

    private inline fun <T> explained(asked: Asked, block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w(TAG, "$asked failed", error)
        Result.failure(PluginProblems.explain(error, asked, networkAccess.isOffline, connectivity.isConnected.value))
    }

    private fun refuse(reason: String, cause: Throwable? = null): Nothing = throw UserFacingException(reason, cause)

    private fun sources(): List<PluginRepositorySource> =
        if (policy.customRepositories) stored.repositories else listOf(policy.defaultRepository)

    private fun isOfficial(source: PluginRepositorySource) = source.url == policy.defaultRepository.url

    private fun installedCopy(repositoryUrl: String, id: String): InstalledPlugin? =
        stored.installed.firstOrNull { it.repositoryUrl == repositoryUrl && it.id == id }

    private fun InstalledPlugin.isSameAs(other: InstalledPlugin) = repositoryUrl == other.repositoryUrl && id == other.id

    private fun publish() {
        _catalog.value = PluginCatalog(
            repositories = sources().map { source ->
                val refresh = refreshes[source.url] ?: Refresh()
                val official = isOfficial(source)
                RepositoryState(
                    source = source,
                    loading = refresh.loading,
                    error = refresh.error,
                    plugins = pluginsOf(source, official),
                    fromApp = official && refresh.error != null && source.url !in indexes,
                )
            },
            installed = stored.installed,
            retainedCredits = stored.retainedCredits,
        )
    }

    private fun pluginsOf(source: PluginRepositorySource, official: Boolean): List<AvailablePlugin> {
        val server = indexes[source.url]?.plugins
        val listed = if (official) bundled.mergedWith(server, InamiConstants.APP_VERSION_CODE) else server.orEmpty().distinctBy { it.id }
        val installed = stored.installed.filter { it.repositoryUrl == source.url }.associateBy { it.id }
        val listedIds = listed.mapTo(hashSetOf()) { it.id }
        return (listed + installed.values.filter { it.id !in listedIds }.map(::toIndexEntry)).map { entry ->
            val own = installed[entry.id]
            AvailablePlugin(
                repository = source,
                entry = entry,
                installed = own,
                compatible = entry.minAppVersion <= InamiConstants.APP_VERSION_CODE,
                inApp = official && bundled.standIn(entry, installed = own != null) != null,
            )
        }
    }

    private fun toIndexEntry(installed: InstalledPlugin) = PluginIndexEntry(
        id = installed.id,
        type = installed.type,
        name = installed.name,
        version = installed.version,
        hosts = installed.hosts,
        sha256 = installed.sha256,
        path = installed.id,
        credit = installed.credit,
        icon = installed.icon,
        accent = installed.accent,
        updated = installed.updated,
        tags = installed.tags,
    )

    private suspend fun ensureLoaded() {
        if (loaded) return
        val saved = runCatching { stateJson.decodeFromString<StoredPlugins>(stateFile.readText()) }
        stored = saved.getOrDefault(StoredPlugins())
        runCatching { lenientJson.decodeFromString(INDEX_CACHE_SERIALIZER, indexCacheFile.readText()) }
            .onSuccess(indexes::putAll)
        moveFormerDefault()
        if (policy.customRepositories && !stored.defaultAdded) {
            stored = stored.copy(
                repositories = listOf(policy.defaultRepository) + stored.repositories.filterNot { it.url == policy.defaultRepository.url },
                defaultAdded = true,
            )
            save()
        }
        // Inami may have stopped halfway through an install or uninstall. A lost state file says nothing about that.
        if (saved.isSuccess) {
            val sources = sourcesOf(stored.installed)
            if (settingsRepository.observeSettings().first().installedSources != sources) {
                settingsRepository.applyInstalledSources(installed = sources, added = InstalledSources())
            }
        }
        loaded = true
        publish()
    }

    /** A default repository that was removed stays removed. */
    private fun moveFormerDefault() {
        val default = policy.defaultRepository
        fun moved(url: String) = if (url in policy.formerDefaultUrls) default.url else url
        policy.formerDefaultUrls.mapNotNull(indexes::remove).firstOrNull()?.let { indexes.putIfAbsent(default.url, it) }
        val current = stored.copy(
            repositories = stored.repositories.map { if (it.url in policy.formerDefaultUrls) default else it }.distinctBy { it.url },
            installed = stored.installed.map { it.copy(repositoryUrl = moved(it.repositoryUrl)) }.distinctBy { it.repositoryUrl to it.id },
        )
        if (current == stored) return
        stored = current
        save()
    }

    private fun save() {
        AtomicFiles.write(stateFile.toPath(), stateJson.encodeToString(StoredPlugins.serializer(), stored).encodeToByteArray())
    }

    private fun saveIndexCache() {
        val urls = sources().mapTo(hashSetOf()) { it.url }
        val kept = indexes.filterKeys { it in urls }
        runCatching { AtomicFiles.write(indexCacheFile.toPath(), stateJson.encodeToString(INDEX_CACHE_SERIALIZER, kept).encodeToByteArray()) }
    }

    /** One run per key at a time that outlives its callers; whoever asks again meanwhile waits for the same one. */
    private inner class SingleFlight<T> {
        private val running = HashMap<String, Deferred<T>>()

        fun join(key: String, block: suspend () -> T): Deferred<T> {
            val job = synchronized(running) {
                running[key]?.takeUnless { it.isCompleted }
                    ?: scope.async(ioDispatcher, CoroutineStart.LAZY) { block() }.also { running[key] = it }
            }
            job.invokeOnCompletion { synchronized(running) { running.remove(key, job) } }
            job.start()
            return job
        }
    }

    private data class Refresh(val loading: Boolean = false, val error: String? = null, val answeredAt: Long? = null) {
        fun isRecent(now: Long): Boolean =
            answeredAt != null && now - answeredAt < if (error == null) LIST_FRESH_MILLIS else RETRY_AFTER_MILLIS
    }

    @Serializable
    private data class StoredPlugins(
        val repositories: List<PluginRepositorySource> = emptyList(),
        val installed: List<InstalledPlugin> = emptyList(),
        val defaultAdded: Boolean = false,
        val retainedCredits: List<RetainedCredit> = emptyList(),
    )

    private companion object {
        const val TAG = "Plugins"
        val INDEX_CACHE_SERIALIZER = MapSerializer(String.serializer(), PluginRepositoryIndex.serializer())
        const val SUPPORTED_FORMAT = 1
        const val MAX_INDEX_BYTES = 512L * 1024
        const val MAX_PLUGIN_BYTES = 64L * 1024
        const val CALL_TIMEOUT_SECONDS = 20L
        const val LIST_FRESH_MILLIS = 60 * 60_000L
        const val RETRY_AFTER_MILLIS = 60_000L
    }
}
