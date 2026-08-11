package com.tanos.inami.remote.audio

enum class ClientAudioSource {
    LOCAL_CACHE,
    ANDROID_STREAM,
    ANDROID_DOWNLOAD,
    ONLINE_RESOLVER,
}

data class ClientAudioSourceState(
    val source: ClientAudioSource,
    val available: Boolean,
    val unavailableReason: String? = null,
)

sealed interface ClientAudioSourceDecision {
    data class Selected(
        val source: ClientAudioSource,
        val fellBackFrom: ClientAudioSource? = null,
    ) : ClientAudioSourceDecision

    data class Unavailable(
        val requested: ClientAudioSource?,
        val reasons: Map<ClientAudioSource, String>,
    ) : ClientAudioSourceDecision
}

object RemoteAudioSourcePolicy {
    val defaultAutomaticPriority: List<ClientAudioSource> = listOf(
        ClientAudioSource.LOCAL_CACHE,
        ClientAudioSource.ANDROID_STREAM,
        ClientAudioSource.ONLINE_RESOLVER,
    )

    fun selectAutomatic(
        priority: List<ClientAudioSource>,
        states: Collection<ClientAudioSourceState>,
    ): ClientAudioSourceDecision = select(
        requested = null,
        priority = priority,
        states = states,
        allowFallback = true,
    )

    fun selectExplicit(
        requested: ClientAudioSource,
        fallbackPriority: List<ClientAudioSource>,
        states: Collection<ClientAudioSourceState>,
        allowFallback: Boolean,
    ): ClientAudioSourceDecision = select(
        requested = requested,
        priority = listOf(requested) + fallbackPriority.filterNot { it == requested },
        states = states,
        allowFallback = allowFallback,
    )

    private fun select(
        requested: ClientAudioSource?,
        priority: List<ClientAudioSource>,
        states: Collection<ClientAudioSourceState>,
        allowFallback: Boolean,
    ): ClientAudioSourceDecision {
        require(priority.isNotEmpty()) { "Audio source priority must not be empty" }
        require(priority.distinct().size == priority.size) { "Audio source priority must be unique" }

        val bySource = states.associateBy(ClientAudioSourceState::source)
        val candidates = if (allowFallback || requested == null) priority else listOf(requested)
        val selected = candidates.firstOrNull { bySource[it]?.available == true }
        if (selected != null) {
            return ClientAudioSourceDecision.Selected(
                source = selected,
                fellBackFrom = requested?.takeIf { it != selected },
            )
        }

        return ClientAudioSourceDecision.Unavailable(
            requested = requested,
            reasons = candidates.associateWith { source ->
                bySource[source]?.unavailableReason ?: "Source unavailable"
            },
        )
    }
}
