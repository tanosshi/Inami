package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.StateFlow

sealed interface MetadataJobState {
    data object Idle : MetadataJobState
    data class Running(val title: String, val completed: Int, val total: Int) : MetadataJobState
    data class Completed(val message: String, val successful: Int, val failed: Int) : MetadataJobState
    data class Failed(val message: String) : MetadataJobState
}

data class MetadataInspectorItem(
    val song: Song,
    val cachedFields: Map<String, String>,
)

interface MetadataService : AutoCloseable {
    val state: StateFlow<MetadataJobState>
    val higherQualityCandidates: StateFlow<List<Song>>
    val inspectorItems: StateFlow<List<MetadataInspectorItem>>
    fun enrich(settings: AppSettings, categories: Set<MetadataEnricherOption> = settings.metadataEnricherOptions)
    fun retry()
    fun cancel()
    fun applyToFiles()
    fun scanHigherQuality()
    fun refreshInspector()
}
