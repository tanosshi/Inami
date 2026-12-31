package com.tanos.inami.data.internal

import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Test

class LegacyTextTest {
    private fun assertReads(text: String, vararg charsets: String) = charsets.forEach { name ->
        assertEquals(name, text, LegacyText.decode(text.toByteArray(Charset.forName(name))))
    }

    @Test
    fun `modern files stay as they are`() {
        assertReads("[00:01.00]Größe, 桜, привет", "UTF-8")
        assertEquals("[00:01.00]桜", LegacyText.decode(byteArrayOf(-17, -69, -65) + "[00:01.00]桜".toByteArray()))
        assertEquals("", LegacyText.decode(ByteArray(0)))
    }

    @Test
    fun `japanese files are readable`() =
        assertReads("[00:12.00]桜の花びらたちが咲く頃\n[00:18.50]どこかで希望の鐘が鳴り響く\n", "Shift_JIS", "EUC-JP", "UTF-16LE")

    @Test
    fun `chinese files are readable`() {
        assertReads("[00:12.00]月亮代表我的心\n[00:18.50]你问我爱你有多深\n", "GB18030")
        assertReads("[00:12.00]月亮代表我的心\n[00:18.50]你問我愛你有多深\n", "Big5")
    }

    @Test
    fun `korean files are readable`() = assertReads("[00:12.00]사랑했지만 그대를 사랑했지만\n[00:18.50]그저 이렇게 멀리서\n", "EUC-KR")

    @Test
    fun `western and cyrillic files are readable`() {
        assertReads("[00:12.00]Où est passée ma tête, déjà là\n[00:18.50]Für dich, größer als schön\n", "windows-1252")
        assertReads("[00:12.00]Выхожу один я на дорогу\n[00:18.50]Сквозь туман кремнистый путь блестит\n", "windows-1251")
    }
}
