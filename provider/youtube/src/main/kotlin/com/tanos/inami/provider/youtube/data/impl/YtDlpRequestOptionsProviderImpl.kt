package com.tanos.inami.provider.youtube.data.impl

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.provider.youtube.network.ytdlp.YtDlpRequestOptions
import com.tanos.inami.provider.youtube.network.ytdlp.YtDlpRequestOptionsProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
internal class YtDlpRequestOptionsProviderImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val settingsRepository: SettingsRepository,
) : YtDlpRequestOptionsProvider {
    private val youtubeMusicPreferences = YouTubeMusicAuthPreferences.create(context)

    override suspend fun get(): YtDlpRequestOptions = YtDlpRequestOptions(
        customArguments = settingsRepository.observeSettings().first().ytDlpCustomArguments,
        youtubeCookieHeader = youtubeMusicPreferences.getString(YouTubeMusicAuthPreferences.COOKIES_KEY, null),
    )
}

internal object YouTubeMusicAuthPreferences {
    const val NAME = "youtube_music_account"
    const val COOKIES_KEY = "cookies"

    fun create(context: Context): SharedPreferences = EncryptedSharedPreferences.create(
        context,
        NAME,
        MasterKey.Builder(context, MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
}
