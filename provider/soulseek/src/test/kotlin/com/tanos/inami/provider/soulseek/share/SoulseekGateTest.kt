package com.tanos.inami.provider.soulseek.share

import com.tanos.inami.common.UserFacingException
import com.tanos.inami.model.SoulseekAccess
import com.tanos.inami.provider.soulseek.data.internal.SoulseekCredentialStore
import com.tanos.inami.provider.soulseek.ui.community.SoulseekStep
import com.tanos.inami.provider.soulseek.ui.community.nextSoulseekStep
import com.tanos.inami.provider.soulseek.ui.community.shareStepLine
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SoulseekGateTest {
    private val login = SoulseekCredentialStore.Credentials("listener", "secret")
    private val account = MutableStateFlow<SoulseekCredentialStore.Account?>(null)
    private val share = MutableStateFlow(ShareState())
    private val config = MutableStateFlow(SoulseekShareConfig())

    private fun TestScope.gate() = SoulseekGate(
        index = mockk { every { state } returns share },
        credentials = mockk {
            every { account } returns this@SoulseekGateTest.account
            every { get() } answers { login.takeIf { this@SoulseekGateTest.account.value?.username != null } }
        },
        settings = mockk {
            every { config } returns this@SoulseekGateTest.config
            every { update(any()) } answers {
                val config = this@SoulseekGateTest.config
                config.value = firstArg<(SoulseekShareConfig) -> SoulseekShareConfig>()(config.value)
            }
        },
        scope = backgroundScope,
    )

    @Test
    fun `everything works right after signing in, with nothing to share`() = runTest(UnconfinedTestDispatcher()) {
        val gate = gate()
        assertNull("unknown until the account is read", gate.current.value)
        account.value = SoulseekCredentialStore.Account(null)
        assertEquals(SoulseekAccess.SIGNED_OUT, gate.current.value?.access)
        assertThrows(UserFacingException::class.java) { gate.login() }

        account.value = SoulseekCredentialStore.Account("listener")
        assertEquals(SoulseekAccess.STARTER, gate.current.value?.access)
        assertEquals(login, gate.login())
    }

    @Test
    fun `only turning sharing off locks it`() = runTest(UnconfinedTestDispatcher()) {
        val gate = gate()
        account.value = SoulseekCredentialStore.Account("listener")
        share.value = ShareState(phase = SharePhase.READY, files = 9)
        assertEquals(SoulseekAccess.OPEN, gate.current.value?.access)
        config.value = SoulseekShareConfig(sharingEnabled = false)
        assertEquals(SoulseekGate.SHARING_OFF_MESSAGE, gate.problem())
        gate.turnSharingOn()
        assertNull(gate.problem())
    }

    @Test
    fun `downloads that fill in do not count as own songs`() = runTest(UnconfinedTestDispatcher()) {
        val gate = gate()
        account.value = SoulseekCredentialStore.Account("listener")
        share.value = ShareState(phase = SharePhase.READY, files = 5, starter = 3)
        val standing = requireNotNull(gate.current.value)
        assertEquals(SoulseekAccess.STARTER, standing.access)
        assertEquals(SoulseekStep.SHARE_SONGS, nextSoulseekStep(enabled = true, standing))
        assertEquals("2 of 5 are yours. 3 downloads fill in until then.", shareStepLine(standing))
        share.value = ShareState(phase = SharePhase.READY, files = 5)
        assertNull(nextSoulseekStep(enabled = true, requireNotNull(gate.current.value)))
    }
}
