package com.tanos.inami.network.lastfm

data class LastFmConfig(
    val apiKey: String,
    val sharedSecret: String,
    val sessionKey: String? = null,
) {
    val isConfigured: Boolean get() = apiKey.isNotBlank() && sharedSecret.isNotBlank()

    companion object {
        val EMPTY = LastFmConfig(apiKey = "", sharedSecret = "")
    }
}

fun interface LastFmConfigProvider {
    fun current(): LastFmConfig
}
