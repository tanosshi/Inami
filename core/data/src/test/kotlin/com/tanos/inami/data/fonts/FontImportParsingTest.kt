package com.tanos.inami.data.fonts

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FontImportParsingTest {

    @Test
    fun `reads typographic family, weight and italic`() {
        val info = FontFileInfo.parse(font(family = "Inter Bold", typographic = "Inter", weight = 700, italic = true, variable = false))!!
        assertEquals("Inter", info.family)
        assertEquals(700, info.weight)
        assertTrue(info.italic)
        assertFalse(info.variable)
    }

    @Test
    fun `falls back to family name and flags variable fonts`() {
        val info = FontFileInfo.parse(font(family = "Figtree", typographic = null, weight = 400, italic = false, variable = true))!!
        assertEquals("Figtree", info.family)
        assertTrue(info.variable)
    }

    @Test
    fun `rejects web fonts, collections and garbage`() {
        assertNull(FontFileInfo.parse("wOF2xxxxxxxxxxxx".toByteArray()))
        assertNull(FontFileInfo.parse("ttcfxxxxxxxxxxxx".toByteArray()))
        assertNull(FontFileInfo.parse(ByteArray(3)))
        assertEquals(FontFileKind.ZIP, sniff(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
        assertEquals(FontFileKind.WEB_FONT, sniff("wOFF".toByteArray()))
        assertEquals(FontFileKind.UNKNOWN, sniff("<htm".toByteArray()))
    }

    @Test
    fun `reads families from google fonts links`() {
        assertEquals(listOf("Inter Tight"), GoogleFontsLink.families("https://fonts.google.com/specimen/Inter+Tight?query=x".toHttpUrl()))
        assertEquals(
            listOf("Roboto", "Open Sans"),
            GoogleFontsLink.families("https://fonts.google.com/share?selection.family=Roboto:wght@400;700|Open+Sans".toHttpUrl()),
        )
        assertEquals(
            listOf("Lora", "Inter"),
            GoogleFontsLink.families("https://fonts.googleapis.com/css2?family=Lora:ital@1&family=Inter".toHttpUrl()),
        )
        assertEquals(emptyList<String>(), GoogleFontsLink.families("https://fonts.google.com/".toHttpUrl()))
        assertNull(GoogleFontsLink.families("https://example.com/font.ttf".toHttpUrl()))
    }

    @Test
    fun `picks the text-size static set and skips other widths`() {
        val inter = listOf("18pt", "24pt", "28pt").flatMap { size ->
            listOf("Regular", "Bold").map { "static/Inter_$size-$it.ttf" to "https://fonts.gstatic.com/$size$it" }
        } + ("Inter-VariableFont_opsz,wght.ttf" to "https://fonts.gstatic.com/v") + ("OFL.txt" to "https://fonts.gstatic.com/ofl")
        assertEquals(listOf("static/Inter_18pt-Regular.ttf", "static/Inter_18pt-Bold.ttf"), GoogleFontsLink.pickFiles("Inter", inter).map { it.first })

        val roboto = listOf("static/Roboto_Condensed-Regular.ttf", "static/Roboto-Regular.ttf", "static/Roboto-Bold.ttf").map { it to it }
        assertEquals(listOf("static/Roboto-Regular.ttf", "static/Roboto-Bold.ttf"), GoogleFontsLink.pickFiles("Roboto", roboto).map { it.first })

        val variableOnly = listOf("NunitoSans-VariableFont_wght.ttf" to "u", "OFL.txt" to "o")
        assertEquals(listOf("NunitoSans-VariableFont_wght.ttf"), GoogleFontsLink.pickFiles("Nunito Sans", variableOnly).map { it.first })
    }

    @Test
    fun `strips the xssi prefix`() {
        assertEquals("{\"a\":1}", GoogleFontsLink.stripXssiPrefix(")]}'\n{\"a\":1}"))
    }

    /** A minimal sfnt with just the tables Inami reads: name, OS/2 and optionally fvar. */
    private fun font(family: String, typographic: String?, weight: Int, italic: Boolean, variable: Boolean): ByteArray {
        val names = buildList {
            add(1 to family)
            if (typographic != null) add(16 to typographic)
        }
        val strings = names.map { it.second.toByteArray(Charsets.UTF_16BE) }
        val name = ByteArrayOutputStream().also { bytes ->
            DataOutputStream(bytes).apply {
                writeShort(0)
                writeShort(names.size)
                writeShort(6 + names.size * 12)
                var offset = 0
                names.forEachIndexed { i, (id, _) ->
                    writeShort(3); writeShort(1); writeShort(0x409); writeShort(id)
                    writeShort(strings[i].size); writeShort(offset)
                    offset += strings[i].size
                }
                strings.forEach(::write)
            }
        }.toByteArray()
        val os2 = ByteArray(96).also {
            it[4] = (weight shr 8).toByte()
            it[5] = weight.toByte()
            it[63] = if (italic) 1 else 0
        }
        val tables = buildList {
            add("OS/2" to os2)
            if (variable) add("fvar" to ByteArray(16))
            add("name" to name)
        }
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            writeInt(0x00010000)
            writeShort(tables.size)
            writeShort(0); writeShort(0); writeShort(0)
            var offset = 12 + tables.size * 16
            tables.forEach { (tag, data) ->
                write(tag.toByteArray(Charsets.ISO_8859_1))
                writeInt(0)
                writeInt(offset)
                writeInt(data.size)
                offset += data.size
            }
            tables.forEach { write(it.second) }
        }
        return out.toByteArray()
    }
}
