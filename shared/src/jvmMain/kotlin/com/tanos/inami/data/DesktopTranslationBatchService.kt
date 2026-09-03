package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.activeTranslationProviders
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient

class DesktopTranslationBatchService(
    private val dao: MetadataCacheDao,
    private val repository: LyricsRepository,
    private val settings: Flow<AppSettings>,
    private val client: OkHttpClient,
    dispatcher: CoroutineDispatcher = Executors.newFixedThreadPool(3).asCoroutineDispatcher(),
) : TranslationBatchService {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val mutableState = MutableStateFlow<TranslationBatchState>(TranslationBatchState.Idle)
    override val state: StateFlow<TranslationBatchState> = mutableState.asStateFlow()
    private var job: Job? = null
    private val translationClient = DesktopTranslationClient(client)

    init {
        scope.launch {
            settings.map { it.autoSaveTranslations && !it.networking.offlineMode && it.networking.translationsEnabled }
                .distinctUntilChanged()
                .collectLatest { enabled -> if (enabled) start() else cancel() }
        }
    }

    override fun start() {
        job?.cancel()
        job = scope.launch {
            runCatching {
                val current = settings.first()
                check(!current.networking.offlineMode) { "Offline mode blocks translation" }
                check(current.networking.translationsEnabled) { "Online translations are disabled" }
                check(current.activeTranslationProviders().isNotEmpty()) { "Enable at least one translation provider" }
                val target = current.translationTargetLanguage.ifBlank { "en" }
                val candidates = dao.songsNeedingTranslation().filterNot { it.hasTranslation && it.translatedLang == target }
                var translated = 0
                var skipped = 0
                var failed = 0
                candidates.forEachIndexed { index, item ->
                    mutableState.value = TranslationBatchState.Running(index, candidates.size, item.title)
                    when (repository.translate(item.songId, item.title, item.artist)) {
                        is InamiResult.Success -> translated++
                        else -> failed++
                    }
                }
                if (current.autoTranslateComments) {
                    val providers = current.activeTranslationProviders().filterNot { it == com.tanos.inami.model.TranslationProvider.MUSIXMATCH }
                    if (providers.isNotEmpty()) dao.all().forEach { row ->
                        if (row.translatedCommentsLang == target && !row.translatedCommentsJson.isNullOrBlank()) return@forEach
                        val raw = row.commentsJson?.takeIf(String::isNotBlank) ?: return@forEach
                        val translatedJson = translateCommentJson(raw, target, providers) ?: return@forEach
                        dao.updateCommentTranslation(row.songId, translatedJson, target)
                    }
                }
                skipped = dao.songsNeedingTranslation().size - candidates.size
                mutableState.value = TranslationBatchState.Completed(translated, skipped, failed)
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) mutableState.value = TranslationBatchState.Cancelled
                else mutableState.value = TranslationBatchState.Failed(error.message ?: "Translation job failed")
            }
        }
    }

    override fun cancel() { job?.cancel() }
    override fun retry() = start()
    override fun close() { scope.cancel() }

    private suspend fun translateCommentJson(
        raw: String,
        target: String,
        providers: List<com.tanos.inami.model.TranslationProvider>,
    ): String? {
        val root = runCatching { Json.parseToJsonElement(raw) }.getOrNull() ?: return null
        val texts = mutableListOf<String>()
        fun collect(element: JsonElement, key: String? = null) {
            when (element) {
                is JsonObject -> element.forEach { (childKey, child) -> collect(child, childKey) }
                is JsonArray -> element.forEach { collect(it, key) }
                is JsonPrimitive -> if (key in setOf("text", "body", "comment", "content") && element.isString) texts += element.content
            }
        }
        collect(root)
        if (texts.isEmpty()) return null
        val translated = translationClient.translate(texts, target, providers)?.lines ?: return null
        var index = 0
        fun replace(element: JsonElement, key: String? = null): JsonElement = when (element) {
            is JsonObject -> JsonObject(element.mapValues { (childKey, child) -> replace(child, childKey) })
            is JsonArray -> JsonArray(element.map { replace(it, key) })
            is JsonPrimitive -> if (key in setOf("text", "body", "comment", "content") && element.isString) {
                JsonPrimitive(translated[index++])
            } else element
        }
        return replace(root).toString()
    }
}
