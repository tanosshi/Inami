package com.tanos.inami.data.internal

import android.content.Context
import android.os.Build
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class MediaStoreChangeTracker @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun hasAudioCountChanged(databaseHasSongs: Boolean): Boolean {
        val currentCount = currentAudioCount() ?: return false
        val currentGeneration = currentGeneration()
        val previousCount = preferences.getInt(KEY_AUDIO_COUNT, COUNT_NOT_SET)
        val previousGeneration = preferences.getLong(KEY_AUDIO_GENERATION, GENERATION_NOT_SET)

        if (previousCount == COUNT_NOT_SET) {
            // Existing installs already have a valid Room cache. Establish the checkpoint without
            // forcing one final expensive launch scan; new installs still need their initial scan.
            if (databaseHasSongs || currentCount == 0) {
                save(currentCount, currentGeneration)
                return false
            }
            return true
        }
        return currentCount != previousCount ||
            currentGeneration?.let { it != previousGeneration } == true
    }

    fun markCurrentAudioCountSynced() {
        currentAudioCount()?.let { count -> save(count, currentGeneration()) }
    }

    private fun currentAudioCount(): Int? = runCatching {
        appContext.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media._ID),
            "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null,
            null,
        )?.use { it.count }
    }.getOrNull()

    private fun currentGeneration(): Long? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            MediaStore.getGeneration(appContext, MediaStore.VOLUME_EXTERNAL)
        }.getOrNull()
    }

    private fun save(count: Int, generation: Long?) {
        preferences.edit()
            .putInt(KEY_AUDIO_COUNT, count)
            .apply {
                if (generation != null) putLong(KEY_AUDIO_GENERATION, generation)
            }
            .apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "library_refresh_state"
        const val KEY_AUDIO_COUNT = "media_store_audio_count"
        const val KEY_AUDIO_GENERATION = "media_store_audio_generation"
        const val COUNT_NOT_SET = -1
        const val GENERATION_NOT_SET = -1L
    }
}
