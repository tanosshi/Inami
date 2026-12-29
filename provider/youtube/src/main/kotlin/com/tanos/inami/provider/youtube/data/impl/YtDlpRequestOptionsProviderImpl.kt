@file:Suppress("DEPRECATION")

package com.tanos.inami.provider.youtube.data.impl

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.provider.youtube.network.ytdlp.YtDlpRequestOptions
import com.tanos.inami.provider.youtube.network.ytdlp.YtDlpRequestOptionsProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
internal class YtDlpRequestOptionsProviderImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val settingsRepository: SettingsRepository,
) : YtDlpRequestOptionsProvider {
    // Opened on first use: the player depends on this class, and the Keystore would hold up the first screen.
    private val youtubeMusicPreferences by lazy { YouTubeMusicAuthPreferences.create(context) }

    override suspend fun get(): YtDlpRequestOptions = YtDlpRequestOptions(
        customArguments = settingsRepository.observeSettings().first().ytDlpCustomArguments,
        youtubeCookieHeader = youtubeMusicPreferences.getString(YouTubeMusicAuthPreferences.COOKIES_KEY, null),
    )
}

internal object YouTubeMusicAuthPreferences {
    const val NAME = "youtube_music_account"
    const val COOKIES_KEY = "cookies"

    // Keystore keys never leave the device, so prefs restored from a backup or another device can't be
    // decrypted. Dropping them only costs a fresh sign-in, instead of crashing every launch.
    fun create(context: Context): SharedPreferences = try {
        open(context)
    } catch (error: GeneralSecurityException) {
        reset(context)
    } catch (error: IOException) {
        reset(context)
    }

    private fun reset(context: Context): SharedPreferences {
        context.deleteSharedPreferences(NAME)
        return open(context)
    }

    private fun open(context: Context): SharedPreferences = EncryptedSharedPreferences.create(
        context,
        NAME,
        MasterKey.Builder(context, MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
}
