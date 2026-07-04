package com.tanos.inami.data.internal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Checks whether the audio-library runtime permission is currently granted. */
@Singleton
internal class AudioPermissionChecker @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun isGranted(): Boolean =
        context.checkSelfPermission(requiredAudioPermission()) == PackageManager.PERMISSION_GRANTED

    private fun requiredAudioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
}

/** Persists the last observed audio-permission state so grant/revoke flips can be detected across launches. */
@Singleton
internal class AudioPermissionStateTracker @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val preferences =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    /** Last recorded state: true/false, or null if never recorded. */
    fun lastGranted(): Boolean? =
        when (preferences.getInt(KEY_AUDIO_PERMISSION_LAST_GRANTED, STATE_NOT_SET)) {
            1 -> true
            0 -> false
            else -> null
        }

    fun record(granted: Boolean) {
        preferences.edit().putInt(KEY_AUDIO_PERMISSION_LAST_GRANTED, if (granted) 1 else 0).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "library_refresh_state"
        const val KEY_AUDIO_PERMISSION_LAST_GRANTED = "audio_permission_last_granted"
        const val STATE_NOT_SET = -1
    }
}
