package com.tanos.inami.network.security

import java.security.GeneralSecurityException
import java.security.KeyStoreException
import javax.crypto.AEADBadTagException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EncryptedStorageTest {
    private var startedOver = 0

    @Test
    fun `a busy Keystore costs no sign-in`() {
        assertEquals("open", open(KeyStoreException("busy"), null))
        assertEquals(0, startedOver)
    }

    @Test
    fun `an unreadable file is started over`() {
        val unreadable = GeneralSecurityException(AEADBadTagException())
        assertEquals("open", open(unreadable, unreadable, null))
        assertEquals(1, startedOver)
    }

    @Test
    fun `a Keystore that stays out of order keeps the file`() {
        val broken = KeyStoreException("broken")
        assertTrue(runCatching { open(broken, broken) }.exceptionOrNull() is KeyStoreException)
        assertEquals(0, startedOver)
    }

    private fun open(vararg answers: Exception?): String {
        val next = answers.iterator()
        return EncryptedStorage.openOrStartOver(
            open = { next.next()?.let { throw it } ?: "open" },
            startOver = { startedOver++ },
            pause = {},
        )
    }
}
