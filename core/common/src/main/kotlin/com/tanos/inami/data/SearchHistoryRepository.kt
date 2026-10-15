package com.tanos.inami.data

import kotlinx.coroutines.flow.Flow

interface SearchHistoryRepository {
    fun observeRecentSearches(): Flow<List<String>>

    fun record(query: String)

    fun remove(query: String)

    fun clear()
}
