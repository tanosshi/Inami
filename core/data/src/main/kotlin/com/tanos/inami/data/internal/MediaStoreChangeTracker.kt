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
        val (currentCount, currentGeneration) = currentAudio() ?: return false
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

    /** The next check finds a change, whatever this phone has. */
    fun forget() = preferences.edit().putInt(KEY_AUDIO_COUNT, COUNT_OF_ANOTHER_PHONE).apply()

    /** [state] must be read before the scan: a song that arrives during it then still counts as a change. */
    fun markSynced(state: AudioState?) {
        state?.let { save(it.count, it.generation) }
    }

    data class AudioState(val count: Int, val generation: Long?)

    /** The generation is that of the audio file changed last: the volume's own also counts photos and screenshots. */
    fun currentAudio(): AudioState? = runCatching {
        val hasGenerations = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        appContext.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(if (hasGenerations) MediaStore.MediaColumns.GENERATION_MODIFIED else MediaStore.Audio.Media._ID),
            "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null,
            if (hasGenerations) "${MediaStore.MediaColumns.GENERATION_MODIFIED} DESC" else null,
        )?.use { cursor ->
            AudioState(
                count = cursor.count,
                generation = if (hasGenerations && cursor.moveToFirst()) cursor.getLong(0) else null,
            )
        }
    }.getOrNull()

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
        const val KEY_AUDIO_GENERATION = "media_store_last_audio_generation"
        const val COUNT_NOT_SET = -1
        const val COUNT_OF_ANOTHER_PHONE = -2
        const val GENERATION_NOT_SET = -1L
    }
}
