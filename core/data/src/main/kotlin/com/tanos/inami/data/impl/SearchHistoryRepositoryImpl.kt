package com.tanos.inami.data.impl

import android.content.Context
import androidx.core.content.edit
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SearchHistoryRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Singleton
internal class SearchHistoryRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) ioDispatcher: CoroutineDispatcher,
) : SearchHistoryRepository {
    // Single IO lane: writes issued before the load finishes apply on top of the persisted history.
    private val serialIo = ioDispatcher.limitedParallelism(1)
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE) }
    private val recent = MutableStateFlow<List<String>?>(null)

    override fun observeRecentSearches(): Flow<List<String>> =
        recent.onStart { withContext(serialIo) { ensureLoaded() } }.filterNotNull()

    override fun record(query: String) {
        val trimmed = query.trim().replace(WHITESPACE, " ")
        if (trimmed.length < MIN_LENGTH) return
        mutate { current ->
            (listOf(trimmed) + current.filterNot { it.equals(trimmed, ignoreCase = true) }).take(MAX_ENTRIES)
        }
    }

    override fun remove(query: String) = mutate { current -> current.filterNot { it == query } }

    override fun clear() = mutate { emptyList() }

    private fun mutate(transform: (List<String>) -> List<String>) {
        applicationScope.launch(serialIo) {
            val next = transform(ensureLoaded())
            if (next == recent.value) return@launch
            recent.value = next
            preferences.edit(commit = true) { putString(KEY_ENTRIES, json.encodeToString(serializer, next)) }
        }
    }

    private fun ensureLoaded(): List<String> =
        recent.value ?: load().also { recent.value = it }

    private fun load(): List<String> =
        preferences.getString(KEY_ENTRIES, null)
            ?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }
            .orEmpty()

    private companion object {
        const val PREFERENCES_NAME = "search_history"
        const val KEY_ENTRIES = "entries"
        const val MAX_ENTRIES = 12
        const val MIN_LENGTH = 2
        val WHITESPACE = Regex("\\s+")
        val json = Json { ignoreUnknownKeys = true }
        val serializer = ListSerializer(String.serializer())
    }
}
