package com.tanos.inami.data.internal

import com.tanos.inami.data.WrongPassphraseException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginBundleCipherTest {

    private val plain = """{"version":1,"soulseek":{"username":"user","password":"hunter2"}}"""

    @Test
    fun `round trips and hides the plain text`() {
        val sealed = LoginBundleCipher.encrypt(plain, "correct horse".toCharArray(), iterations = 1_000)
        assertFalse(sealed.contains("hunter2"))
        assertTrue(LoginBundleCipher.isEncrypted(sealed))
        assertEquals(plain, LoginBundleCipher.decrypt(sealed, "correct horse".toCharArray()))
    }

    @Test(expected = WrongPassphraseException::class)
    fun `wrong passphrase is reported as such`() {
        val sealed = LoginBundleCipher.encrypt(plain, "correct horse".toCharArray(), iterations = 1_000)
        LoginBundleCipher.decrypt(sealed, "wrong horse!".toCharArray())
    }

    @Test
    fun `every export uses a fresh salt and iv`() {
        val a = LoginBundleCipher.encrypt(plain, "correct horse".toCharArray(), iterations = 1_000)
        val b = LoginBundleCipher.encrypt(plain, "correct horse".toCharArray(), iterations = 1_000)
        assertNotEquals(a, b)
    }

    @Test
    fun `legacy plain bundles are not mistaken for encrypted ones`() {
        assertFalse(LoginBundleCipher.isEncrypted(plain))
        assertFalse(LoginBundleCipher.isEncrypted("not json"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `short passphrases are rejected`() {
        LoginBundleCipher.encrypt(plain, "short".toCharArray(), iterations = 1_000)
    }
}
