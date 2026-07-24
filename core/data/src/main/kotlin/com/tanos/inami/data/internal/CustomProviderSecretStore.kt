package com.tanos.inami.data.internal

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.tanos.inami.model.CustomMetadataProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class CustomProviderSecretStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val securePreferences: SharedPreferences? = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            PREFERENCES_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrNull()

    fun replace(providers: List<CustomMetadataProvider>): Boolean {
        val headers = providers.flatMap { provider ->
            provider.headers.map { (name, value) ->
                encodedKey(provider.id, name) to value
            }
        }
        val preferences = securePreferences ?: return headers.isEmpty()
        return runCatching {
            preferences.edit()
                .clear()
                .apply {
                    headers.forEach { (key, value) -> putString(key, value) }
                }
                .commit()
        }.getOrDefault(false)
    }

    fun hydrate(providers: List<CustomMetadataProvider>): List<CustomMetadataProvider> {
        val stored = securePreferences?.all.orEmpty()
            .mapNotNull { (key, value) ->
                val parts = key.split(KEY_SEPARATOR, limit = 2)
                if (parts.size != 2 || value !is String) return@mapNotNull null
                val providerId = decode(parts[0]) ?: return@mapNotNull null
                val headerName = decode(parts[1]) ?: return@mapNotNull null
                Triple(providerId, headerName, value)
            }
            .groupBy(Triple<String, String, String>::first)
        return providers.map { provider ->
            val headers = stored[provider.id].orEmpty()
                .associate { (_, name, value) -> name to value }
            provider.copy(headers = headers)
        }
    }

    private fun encodedKey(providerId: String, headerName: String): String =
        "${encode(providerId)}$KEY_SEPARATOR${encode(headerName)}"

    private fun encode(value: String): String =
        Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP)

    private fun decode(value: String): String? = runCatching {
        Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP).toString(Charsets.UTF_8)
    }.getOrNull()

    private companion object {
        const val PREFERENCES_NAME = "custom_provider_secure"
        const val KEY_SEPARATOR = "."
    }
}

internal fun List<CustomMetadataProvider>.withoutStoredHeaders(): List<CustomMetadataProvider> =
    map { provider -> provider.copy(headers = emptyMap()) }
