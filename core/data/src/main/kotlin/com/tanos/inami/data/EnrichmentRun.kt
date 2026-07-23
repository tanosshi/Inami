package com.tanos.inami.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class EnrichmentCategoryState {
    WAITING,
    RUNNING,
    SUCCESSFUL,
    NO_MATCH,
    SKIPPED,
    FAILED,
    RETRYING,
    CANCELLED,
}

@Serializable
enum class EnrichmentRunState {
    RUNNING,
    WAITING,
    PAUSED,
    COMPLETED,
    COMPLETED_WITH_WARNINGS,
    FAILED,
    CANCELLED,
    SUPERSEDED,
    DISMISSED,
}

@Serializable
data class EnrichmentCategoryProgress(
    val songId: Long,
    val songTitle: String,
    val category: String,
    val state: EnrichmentCategoryState,
    val reason: String? = null,
    val retrySafe: Boolean = false,
    val attempt: Int = 1,
    val updatedAtMillis: Long,
)

@Serializable
data class EnrichmentRunSnapshot(
    val runId: String,
    val state: EnrichmentRunState,
    val requestedCategories: Set<String>,
    val startedAtMillis: Long,
    val updatedAtMillis: Long,
    val currentSongId: Long? = null,
    val currentSongTitle: String? = null,
    val currentCategory: String? = null,
    val completedSongs: Int = 0,
    val failedSongs: Int = 0,
    val totalSongs: Int = 0,
    val items: List<EnrichmentCategoryProgress> = emptyList(),
    val supersededRunIds: List<String> = emptyList(),
) {
    val warningCount: Int
        get() = items.count { it.state in WARNING_STATES }

    val isActive: Boolean
        get() = state in ACTIVE_STATES

    fun updateCategory(progress: EnrichmentCategoryProgress): EnrichmentRunSnapshot {
        val updated = items
            .filterNot { it.songId == progress.songId && it.category == progress.category }
            .plus(progress)
            .sortedWith(compareBy(EnrichmentCategoryProgress::songId, EnrichmentCategoryProgress::category))
        return copy(
            state = when (progress.state) {
                EnrichmentCategoryState.RETRYING -> EnrichmentRunState.WAITING
                EnrichmentCategoryState.CANCELLED -> EnrichmentRunState.CANCELLED
                else -> EnrichmentRunState.RUNNING
            },
            updatedAtMillis = progress.updatedAtMillis,
            currentSongId = progress.songId,
            currentSongTitle = progress.songTitle,
            currentCategory = progress.category,
            items = updated,
        )
    }

}

private val WARNING_STATES = setOf(
    EnrichmentCategoryState.NO_MATCH,
    EnrichmentCategoryState.FAILED,
    EnrichmentCategoryState.RETRYING,
)

private val ACTIVE_STATES = setOf(
    EnrichmentRunState.RUNNING,
    EnrichmentRunState.WAITING,
    EnrichmentRunState.PAUSED,
)

internal object EnrichmentRunCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(snapshot: EnrichmentRunSnapshot): String = json.encodeToString(snapshot)

    fun decode(value: String?): EnrichmentRunSnapshot? =
        value?.takeIf(String::isNotBlank)?.let { encoded ->
            runCatching { json.decodeFromString<EnrichmentRunSnapshot>(encoded) }.getOrNull()
        }
}

internal fun newEnrichmentRun(
    runId: String,
    requestedCategories: Set<String>,
    totalSongs: Int,
    previous: EnrichmentRunSnapshot?,
    nowMillis: Long,
): EnrichmentRunSnapshot {
    val superseded = buildList {
        addAll(previous?.supersededRunIds.orEmpty())
        if (previous?.isActive == true && previous.runId != runId) add(previous.runId)
    }.distinct().takeLast(MAX_SUPERSEDED_RUN_IDS)
    return EnrichmentRunSnapshot(
        runId = runId,
        state = EnrichmentRunState.RUNNING,
        requestedCategories = requestedCategories,
        startedAtMillis = nowMillis,
        updatedAtMillis = nowMillis,
        totalSongs = totalSongs,
        supersededRunIds = superseded,
    )
}

private const val MAX_SUPERSEDED_RUN_IDS = 20
