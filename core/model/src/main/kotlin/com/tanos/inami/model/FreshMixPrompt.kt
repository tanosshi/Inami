package com.tanos.inami.model

/** The "Want something different?" offer raised when listening looks stuck or restarts after a break. */
sealed interface FreshMixPrompt {
    data object Hidden : FreshMixPrompt

    data class Offer(val signal: BoredSignal, val id: Long) : FreshMixPrompt

    data object Starting : FreshMixPrompt
}
