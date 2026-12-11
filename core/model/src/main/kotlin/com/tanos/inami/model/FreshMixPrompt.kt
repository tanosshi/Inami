package com.tanos.inami.model

sealed interface FreshMixPrompt {
    data object Hidden : FreshMixPrompt

    data class Offer(val signal: BoredSignal, val id: Long) : FreshMixPrompt

    data class Starting(
        val seedTitle: String? = null,
        val artworkUri: String? = null,
        val similar: Boolean = false,
    ) : FreshMixPrompt

    data class Failed(val message: String, val id: Long) : FreshMixPrompt
}

sealed interface FreshMixChoice {
    data object Surprise : FreshMixChoice

    data class Library(val song: Song) : FreshMixChoice

    data class Online(val track: RemoteTrack) : FreshMixChoice
}
