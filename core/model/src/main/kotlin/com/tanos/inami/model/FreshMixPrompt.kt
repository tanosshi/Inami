package com.tanos.inami.model

/** The "Want something different?" offer raised when listening looks stuck or restarts after a break. */
sealed interface FreshMixPrompt {
    data object Hidden : FreshMixPrompt

    data class Offer(val signal: BoredSignal, val id: Long) : FreshMixPrompt

    /** A radio is being built around [seedTitle]; null while a song is still being picked for the user. */
    data class Starting(val seedTitle: String? = null, val artworkUri: String? = null) : FreshMixPrompt

    data class Failed(val message: String, val id: Long) : FreshMixPrompt
}

/** The song a fresh mix grows from. */
sealed interface FreshMixChoice {
    /** A loved song by an artist the user wasn't just tired of. */
    data object Surprise : FreshMixChoice

    data class Library(val song: Song) : FreshMixChoice

    /** A song found online; it doesn't have to be in the library. */
    data class Online(val track: RemoteTrack) : FreshMixChoice
}
