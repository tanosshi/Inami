package com.tanos.inami.data.internal

import android.content.Context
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
        val previousCount = preferences.getInt(KEY_AUDIO_COUNT, COUNT_NOT_SET)

        if (previousCount == COUNT_NOT_SET) {
            // Existing installs already have a valid Room cache. Establish the checkpoint without
            // forcing one final expensive launch scan; new installs still need their initial scan.
            if (databaseHasSongs || currentCount == 0) {
                save(currentCount)
                return false
            }
            return true
        }
        return currentCount != previousCount
    }

    fun markCurrentAudioCountSynced() {
        currentAudioCount()?.let(::save)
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

    private fun save(count: Int) {
        preferences.edit().putInt(KEY_AUDIO_COUNT, count).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "library_refresh_state"
        const val KEY_AUDIO_COUNT = "media_store_audio_count"
        const val COUNT_NOT_SET = -1
    }
}
