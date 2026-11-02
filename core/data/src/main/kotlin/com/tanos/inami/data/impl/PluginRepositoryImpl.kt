package com.tanos.inami.data.impl

import android.content.Context
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.AtomicFiles
import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.data.PluginCatalog
import com.tanos.inami.data.PluginPolicy
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.data.RepositoryState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.sources.MetadataExtensions
import com.tanos.inami.data.plugins.PluginValidation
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
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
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
    private val okHttpClient: OkHttpClient,
    private val settingsRepository: SettingsRepository,
    private val policy: PluginPolicy,
    private val extensions: MetadataExtensions,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : PluginRepository {
    private val stateFile get() = File(context.filesDir, "plugins/state.json")
    private val stateJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // Plugin files are decoded strictly: an unknown field is refused instead of silently dropped.
    private val strictJson = Json { ignoreUnknownKeys = false }
    private val lenientJson = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var loaded = false
    private var stored = StoredPlugins()
    private val indexCacheFile get() = File(context.filesDir, "plugins/index-cache.json")
    private val indexes = java.util.concurrent.ConcurrentHashMap<String, PluginRepositoryIndex>()

    private val _catalog = MutableStateFlow(PluginCatalog())
    override val catalog: StateFlow<PluginCatalog> = _catalog.asStateFlow()

    override val canAddRepositories: Boolean get() = policy.customRepositories

    override suspend fun loadInstalled() = withContext(ioDispatcher) { mutex.withLock { ensureLoaded() } }

    override suspend fun refresh() = withContext(ioDispatcher) {
        mutex.withLock { ensureLoaded() }
        val sources = sources()
        _catalog.update { catalog ->
            catalog.copy(repositories = sources.map { source ->
                catalog.repositories.firstOrNull { it.source.url == source.url }?.copy(loading = true, error = null)
                    ?: RepositoryState(source, loading = true)
            })
        }
        publish()
        coroutineScope {
            sources.map { source -> async { source to fetchIndex(source) } }.awaitAll()
        }.forEach { (source, result) ->
            result.onSuccess { index -> indexes[source.url] = index }
            setRepositoryState(source, error = result.exceptionOrNull()?.let(::describe))
        }
        mutex.withLock { saveIndexCache() }
        publish()
    }

    override suspend fun addRepository(url: String): Result<PluginRepositorySource> = withContext(ioDispatcher) {
        if (!policy.customRepositories) {
            return@withContext Result.failure(IllegalStateException("This version of Inami uses its own repository only"))
        }
        val normalized = PluginValidation.normalizeRepositoryUrl(url)
            ?: return@withContext Result.failure(IllegalArgumentException("Enter an https:// repository address"))
        mutex.withLock { ensureLoaded() }
        if (sources().any { it.url == normalized }) {
            return@withContext Result.failure(IllegalArgumentException("That repository is already added"))
        }
        val provisional = PluginRepositorySource(url = normalized, name = normalized.removePrefix("https://"))
        fetchIndex(provisional).fold(
            onSuccess = { index ->
                val source = provisional.copy(name = index.name.ifBlank { provisional.name })
                indexes[source.url] = index
                mutex.withLock {
                    stored = stored.copy(repositories = stored.repositories + source)
                    save()
                    saveIndexCache()
                }
                setRepositoryState(source, error = null)
                publish()
                Result.success(source)
            },
            onFailure = { Result.failure(IOException(describe(it), it)) },
        )
    }

    override suspend fun removeRepository(source: PluginRepositorySource) = withContext(ioDispatcher) {
        if (!policy.customRepositories) return@withContext
        mutex.withLock {
            ensureLoaded()
            stored = stored.copy(repositories = stored.repositories.filterNot { it.url == source.url })
            save()
            indexes.remove(source.url)
            saveIndexCache()
        }
        _catalog.update { catalog -> catalog.copy(repositories = catalog.repositories.filterNot { it.source.url == source.url }) }
        publish()
    }

    override suspend fun previewLink(url: String): Result<AvailablePlugin> = withContext(ioDispatcher) {
        try {
            if (!policy.customRepositories) error("This version of Inami installs plugins from its own repository only")
            val fileUrl = url.trim().takeIf { PluginValidation.hostOf(it) != null }
                ?: error("Enter the https:// address of a plugin file")
            val bytes = download(fileUrl, MAX_PLUGIN_BYTES)
            val text = bytes.decodeToString()
            val fields = runCatching { lenientJson.parseToJsonElement(text).jsonObject }.getOrNull()
                ?: error("That link isn't a plugin file")
            val (type, id, name, hosts) = describeLinked(fields, text)
            val entry = PluginIndexEntry(
                id = id,
                type = type,
                name = name,
                description = "From ${PluginValidation.hostOf(fileUrl)}",
                version = 1,
                hosts = hosts,
                sha256 = PluginValidation.sha256(bytes),
                path = "",
            )
            mutex.withLock { ensureLoaded() }
            val installed = stored.installed.firstOrNull { it.repositoryUrl == fileUrl && it.id == id }
            Result.success(AvailablePlugin(PluginRepositorySource(fileUrl, name), entry, installed, compatible = true))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(IOException(describe(error), error))
        }
    }

    override suspend fun install(plugin: AvailablePlugin): Result<InstalledPlugin> = withContext(ioDispatcher) {
        try {
            if (!plugin.compatible) error("This plugin needs a newer version of Inami")
            val entry = plugin.entry
            val fileUrl = if (plugin.fromLink) {
                if (!policy.customRepositories) error("This version of Inami installs plugins from its own repository only")
                plugin.repository.url
            } else {
                PluginValidation.pluginFileUrl(plugin.repository.url, entry.path) ?: error("The plugin's file address isn't valid")
            }
            val bytes = download(fileUrl, MAX_PLUGIN_BYTES)
            if (!PluginValidation.hashMatches(bytes, entry.sha256)) error("The plugin file doesn't match its published hash")
            val text = bytes.decodeToString()
            val installed = when (entry.type) {
                PluginType.METADATA -> installMetadata(plugin.repository, entry, text)
                PluginType.THEME -> installTheme(plugin.repository, entry, text)
                PluginType.SOURCE -> installSource(plugin.repository, entry, text)
            }.copy(credit = entry.credit)
            mutex.withLock {
                ensureLoaded()
                stored = stored.copy(
                    installed = stored.installed.filterNot { it.repositoryUrl == installed.repositoryUrl && it.id == installed.id } + installed,
                    retainedCredits = stored.retainedCredits.filterNot { it.id == installed.id },
                )
                save()
            }
            installed.source?.let { source ->
                settingsRepository.applyInstalledSources(
                    installed = installedSources(),
                    added = InstalledSources(source.options.toSet(), source.translations.toSet()),
                )
            }
            publish()
            Result.success(installed)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(IOException(describe(error), error))
        }
    }

    override suspend fun uninstall(installed: InstalledPlugin) = withContext(ioDispatcher) {
        if (installed.type == PluginType.METADATA) {
            val providers = settingsRepository.observeSettings().first().customMetadataProviders
            settingsRepository.setCustomMetadataProviders(providers.filterNot { it.id == installed.targetId })
        }
        mutex.withLock {
            ensureLoaded()
            // Covers, photos and tags it fetched stay in the library, so its credit stays too.
            val retained = installed.credit?.takeIf { installed.type == PluginType.SOURCE }
                ?.let { RetainedCredit(installed.id, installed.name, it) }
            stored = stored.copy(
                installed = stored.installed.filterNot { it.repositoryUrl == installed.repositoryUrl && it.id == installed.id },
                retainedCredits = stored.retainedCredits.filterNot { it.id == installed.id } + listOfNotNull(retained),
            )
            save()
        }
        if (installed.type == PluginType.SOURCE) {
            settingsRepository.applyInstalledSources(installed = installedSources(), added = InstalledSources())
        }
        publish()
    }

    override suspend fun applyTheme(installed: InstalledPlugin) {
        val theme = installed.theme ?: return
        val color = PluginValidation.parseColor(theme.seedColor) ?: return
        settingsRepository.setUseDynamicColor(false)
        settingsRepository.setCustomSeedColor(color)
        settingsRepository.setAmoledDark(theme.amoledDark)
        theme.cornerRadiusDp?.let { settingsRepository.setCornerRadiusDp(it) }
    }

    private suspend fun installMetadata(source: PluginRepositorySource, entry: PluginIndexEntry, text: String): InstalledPlugin {
        val definition = decode<MetadataPluginDefinition>(text)
        PluginValidation.checkMetadata(definition, entry)?.let(::error)
        val targetId = "plugin:${source.url.removePrefix("https://")}:${entry.id}"
        val providers = settingsRepository.observeSettings().first().customMetadataProviders
        val enabled = providers.firstOrNull { it.id == targetId }?.enabled ?: true
        val provider = PluginValidation.toProvider(definition, targetId, enabled)
        settingsRepository.setCustomMetadataProviders(providers.filterNot { it.id == targetId } + provider)
        return InstalledPlugin(source.url, entry.id, entry.type, entry.name, entry.version, entry.hosts, entry.sha256, targetId)
    }

    private fun installTheme(source: PluginRepositorySource, entry: PluginIndexEntry, text: String): InstalledPlugin {
        val definition = decode<ThemePluginDefinition>(text)
        PluginValidation.checkTheme(definition, entry)?.let(::error)
        return InstalledPlugin(source.url, entry.id, entry.type, entry.name, entry.version, entry.hosts, entry.sha256, entry.id, definition)
    }

    private fun installSource(source: PluginRepositorySource, entry: PluginIndexEntry, text: String): InstalledPlugin {
        val definition = decodeSource(text)
        if (definition.id != entry.id) error("The plugin file doesn't match its listing")
        val missing = (definition.options - extensions.availableOptions).size +
            (definition.translations - extensions.availableTranslations).size
        if (missing > 0 || definition.options.isEmpty() && definition.translations.isEmpty()) {
            error("This source isn't part of this version of Inami")
        }
        return InstalledPlugin(
            source.url, entry.id, entry.type, entry.name, entry.version, entry.hosts, entry.sha256, entry.id,
            source = definition,
        )
    }

    /** A source plugin naming an option this build doesn't know comes from a newer Inami. */
    private fun decodeSource(text: String): SourcePluginDefinition = try {
        strictJson.decodeFromString<SourcePluginDefinition>(text)
    } catch (error: SerializationException) {
        throw IllegalStateException("This plugin needs a newer version of Inami", error)
    }

    private fun installedSources(): InstalledSources {
        val sources = stored.installed.mapNotNull { it.source }
        return InstalledSources(
            options = sources.flatMapTo(hashSetOf()) { it.options },
            translations = sources.flatMapTo(hashSetOf()) { it.translations },
        )
    }

    private data class LinkedPlugin(val type: PluginType, val id: String, val name: String, val hosts: List<String>)

    /** Recognises a plugin file by its fields and checks it the same way an installed one is checked. */
    private fun describeLinked(fields: JsonObject, text: String): LinkedPlugin = when {
        "urlTemplate" in fields -> {
            val definition = decode<MetadataPluginDefinition>(text)
            val host = PluginValidation.hostOf(definition.urlTemplate) ?: error("The plugin's address must be a fixed https:// host")
            LinkedPlugin(PluginType.METADATA, definition.id, definition.name, listOf(host))
        }
        "seedColor" in fields -> {
            val definition = decode<ThemePluginDefinition>(text)
            LinkedPlugin(PluginType.THEME, definition.id, definition.name, emptyList())
        }
        "options" in fields || "translations" in fields -> {
            val definition = decodeSource(text)
            LinkedPlugin(PluginType.SOURCE, definition.id, definition.name, emptyList())
        }
        else -> error("That link isn't a plugin file")
    }

    private inline fun <reified T> decode(text: String): T = try {
        strictJson.decodeFromString<T>(text)
    } catch (error: SerializationException) {
        throw IllegalStateException("The plugin file has fields Inami doesn't accept", error)
    }

    private fun fetchIndex(source: PluginRepositorySource): Result<PluginRepositoryIndex> = runCatching {
        val bytes = download("${source.url}/index.json", MAX_INDEX_BYTES)
        val index = lenientJson.decodeFromString<PluginRepositoryIndex>(bytes.decodeToString())
        if (index.formatVersion > SUPPORTED_FORMAT) error("This repository needs a newer version of Inami")
        index
    }

    private fun download(url: String, limit: Long): ByteArray {
        val request = Request.Builder().url(url).get().build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Server answered ${response.code}")
            val body = response.body ?: throw IOException("Server sent nothing")
            if (body.contentLength() > limit) throw IOException("File is too large")
            val bytes = body.byteStream().use { stream ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                while (true) {
                    val n = stream.read(chunk)
                    if (n < 0) break
                    buffer.write(chunk, 0, n)
                    if (buffer.size() > limit) throw IOException("File is too large")
                }
                buffer.toByteArray()
            }
            return bytes
        }
    }

    private fun sources(): List<PluginRepositorySource> =
        if (policy.customRepositories) stored.repositories else listOf(policy.defaultRepository)

    private fun setRepositoryState(source: PluginRepositorySource, error: String?) {
        _catalog.update { catalog ->
            val updated = RepositoryState(source, loading = false, error = error)
            val list = catalog.repositories
            catalog.copy(
                repositories = if (list.any { it.source.url == source.url }) {
                    list.map { if (it.source.url == source.url) updated.copy(plugins = it.plugins) else it }
                } else {
                    list + updated
                },
            )
        }
    }

    private fun publish() {
        val installed = stored.installed
        _catalog.update { catalog ->
            catalog.copy(
                installed = installed,
                retainedCredits = stored.retainedCredits,
                repositories = catalog.repositories.map { state ->
                    val url = state.source.url
                    val listed = indexes[url]?.plugins.orEmpty()
                    val listedIds = listed.mapTo(hashSetOf()) { it.id }
                    // Installed plugins stay visible while their repository is unreachable or no longer lists them.
                    val unlisted = installed.filter { it.repositoryUrl == url && it.id !in listedIds }.map(::toIndexEntry)
                    state.copy(
                        plugins = (listed + unlisted).map { entry ->
                            AvailablePlugin(
                                repository = state.source,
                                entry = entry,
                                installed = installed.firstOrNull { it.repositoryUrl == state.source.url && it.id == entry.id },
                                compatible = entry.minAppVersion <= InamiConstants.APP_VERSION_CODE,
                            )
                        },
                    )
                },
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
    )

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        stored = runCatching { stateJson.decodeFromString<StoredPlugins>(stateFile.readText()) }.getOrDefault(StoredPlugins())
        runCatching { lenientJson.decodeFromString(INDEX_CACHE_SERIALIZER, indexCacheFile.readText()) }
            .getOrNull()
            ?.forEach { (url, index) -> indexes.putIfAbsent(url, index) }
        // The full build adds its default repository once; removing it afterwards sticks.
        if (policy.customRepositories && !stored.defaultAdded) {
            stored = stored.copy(
                repositories = listOf(policy.defaultRepository) + stored.repositories.filterNot { it.url == policy.defaultRepository.url },
                defaultAdded = true,
            )
            save()
        }
        _catalog.update { it.copy(installed = stored.installed) }
    }

    private fun save() {
        AtomicFiles.write(stateFile.toPath(), stateJson.encodeToString(StoredPlugins.serializer(), stored).encodeToByteArray())
    }

    /** The last index each repository served, so its listing survives a restart without network. */
    private fun saveIndexCache() {
        val urls = sources().mapTo(hashSetOf()) { it.url }
        val kept = indexes.filterKeys { it in urls }
        runCatching { AtomicFiles.write(indexCacheFile.toPath(), stateJson.encodeToString(INDEX_CACHE_SERIALIZER, kept).encodeToByteArray()) }
    }

    private fun describe(error: Throwable): String = when (error) {
        is IllegalStateException, is IllegalArgumentException -> error.message ?: "The plugin was refused"
        is SerializationException -> "The repository's index isn't valid"
        is UnknownHostException -> "Offline or unknown address"
        is SocketTimeoutException -> "Timed out"
        is ConnectException -> "Connection refused"
        is SSLException -> "Secure connection failed"
        is IOException -> error.message ?: "Network error"
        else -> error.message ?: "Something went wrong"
    }

    @Serializable
    private data class StoredPlugins(
        val repositories: List<PluginRepositorySource> = emptyList(),
        val installed: List<InstalledPlugin> = emptyList(),
        val defaultAdded: Boolean = false,
        val retainedCredits: List<RetainedCredit> = emptyList(),
    )

    private companion object {
        val INDEX_CACHE_SERIALIZER = MapSerializer(String.serializer(), PluginRepositoryIndex.serializer())
        const val SUPPORTED_FORMAT = 1
        const val MAX_INDEX_BYTES = 512L * 1024
        const val MAX_PLUGIN_BYTES = 64L * 1024
    }
}
