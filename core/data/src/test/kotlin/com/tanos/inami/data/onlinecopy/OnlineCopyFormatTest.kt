package com.tanos.inami.data.onlinecopy

import com.tanos.inami.data.WrongPassphraseException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class OnlineCopyFormatTest {
    private val password = "correct horse".toCharArray()

    @Test
    fun `a locked copy opens with its password and hides the text`() {
        val locked = OnlineCopyFormat.lock("hello é 音楽", password, iterations = 1_000)
        assertFalse(locked.decodeToString().contains("hello"))
        assertEquals("hello é 音楽", OnlineCopyFormat.unlock(locked, password))
    }

    @Test
    fun `another password or a changed file does not open`() {
        val locked = OnlineCopyFormat.lock("hello", password, iterations = 1_000)
        assertThrows(WrongPassphraseException::class.java) { OnlineCopyFormat.unlock(locked, "wrong horse".toCharArray()) }
        locked[locked.lastIndex] = (locked.last() + 1).toByte()
        assertThrows(WrongPassphraseException::class.java) { OnlineCopyFormat.unlock(locked, password) }
    }

    @Test
    fun `other files and absurd iteration counts are turned down`() {
        assertNull(OnlineCopyFormat.unlock(ByteArray(0), password))
        assertNull(OnlineCopyFormat.unlock("<html>not a copy at all, but long enough to be one</html>".encodeToByteArray(), password))
        val locked = OnlineCopyFormat.lock("hello", password, iterations = 1_000)
        locked[10] = 0x7f
        assertNull(OnlineCopyFormat.unlock(locked, password))
    }
}
