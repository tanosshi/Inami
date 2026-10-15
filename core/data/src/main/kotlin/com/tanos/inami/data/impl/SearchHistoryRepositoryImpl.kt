package com.tanos.inami.data.impl

import android.content.Context
import com.tanos.inami.data.SearchHistoryRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Singleton
internal class SearchHistoryRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
) : SearchHistoryRepository {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val recent = MutableStateFlow(load())

    override fun observeRecentSearches(): Flow<List<String>> = recent.asStateFlow()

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
        recent.update(transform)
        preferences.edit().putString(KEY_ENTRIES, json.encodeToString(serializer, recent.value)).apply()
    }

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
