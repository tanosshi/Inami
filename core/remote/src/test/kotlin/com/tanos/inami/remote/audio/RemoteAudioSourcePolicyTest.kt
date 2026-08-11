package com.tanos.inami.remote.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteAudioSourcePolicyTest {
    private val states = listOf(
        ClientAudioSourceState(ClientAudioSource.LOCAL_CACHE, available = false, "Cache miss"),
        ClientAudioSourceState(ClientAudioSource.ANDROID_STREAM, available = true),
        ClientAudioSourceState(ClientAudioSource.ANDROID_DOWNLOAD, available = true),
        ClientAudioSourceState(ClientAudioSource.ONLINE_RESOLVER, available = true),
    )

    @Test
    fun `automatic respects configured order`() {
        val decision = RemoteAudioSourcePolicy.selectAutomatic(
            priority = listOf(
                ClientAudioSource.LOCAL_CACHE,
                ClientAudioSource.ONLINE_RESOLVER,
                ClientAudioSource.ANDROID_STREAM,
            ),
            states = states,
        ) as ClientAudioSourceDecision.Selected

        assertEquals(ClientAudioSource.ONLINE_RESOLVER, decision.source)
        assertNull(decision.fellBackFrom)
    }

    @Test
    fun `explicit source falls back visibly when enabled`() {
        val decision = RemoteAudioSourcePolicy.selectExplicit(
            requested = ClientAudioSource.LOCAL_CACHE,
            fallbackPriority = listOf(ClientAudioSource.ANDROID_STREAM),
            states = states,
            allowFallback = true,
        ) as ClientAudioSourceDecision.Selected

        assertEquals(ClientAudioSource.ANDROID_STREAM, decision.source)
        assertEquals(ClientAudioSource.LOCAL_CACHE, decision.fellBackFrom)
    }

    @Test
    fun `explicit source returns error without fallback`() {
        val decision = RemoteAudioSourcePolicy.selectExplicit(
            requested = ClientAudioSource.LOCAL_CACHE,
            fallbackPriority = listOf(ClientAudioSource.ANDROID_STREAM),
            states = states,
            allowFallback = false,
        )

        assertTrue(decision is ClientAudioSourceDecision.Unavailable)
        assertEquals(
            mapOf(ClientAudioSource.LOCAL_CACHE to "Cache miss"),
            (decision as ClientAudioSourceDecision.Unavailable).reasons,
        )
    }
}
