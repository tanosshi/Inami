package com.tanos.inami.provider.soulseek.presence

import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.provider.soulseek.data.internal.SoulseekCredentialStore
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import org.junit.Test

class SoulseekPresenceTest {

    @Test
    fun `creating it and coming to the front never wait for the saved login`() {
        val credentials = mockk<SoulseekCredentialStore>(relaxed = true)
        val settings = mockk<SettingsRepository> { every { observeSettings() } returns flowOf(AppSettings()) }

        SoulseekPresence(
            context = mockk(),
            client = mockk(),
            credentials = credentials,
            settings = mockk(),
            index = mockk(relaxed = true),
            gate = mockk(),
            networkState = mockk(),
            connectivity = mockk(),
            settingsRepository = settings,
            offlinePolicy = mockk(),
            scope = mockk(),
        ).setForeground(true)

        verify(exactly = 0) { credentials.get() }
    }
}
