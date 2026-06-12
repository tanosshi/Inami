package com.tanos.inami.data

import com.tanos.inami.model.ColorSource
import com.tanos.inami.model.ThemePreset
import kotlinx.coroutines.flow.Flow

interface ThemeRepository {
    fun observePresets(): Flow<List<ThemePreset>>

    suspend fun upsertPreset(preset: ThemePreset)

    suspend fun deletePreset(presetId: String)

    fun observeAlbumSeed(): Flow<Long?>

    suspend fun setAlbumSeed(argb: Long?)

    fun observeColorSource(): Flow<ColorSource>
}
