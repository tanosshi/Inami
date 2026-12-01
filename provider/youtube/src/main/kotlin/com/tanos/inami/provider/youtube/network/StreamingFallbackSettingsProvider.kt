package com.tanos.inami.provider.youtube.network

import com.tanos.inami.model.StreamingFallbackSettings

/** The user's streaming fallback choices, read fresh on every use; the data layer owns the settings. */
fun interface StreamingFallbackSettingsProvider {
    suspend fun get(): StreamingFallbackSettings
}
