package com.tanos.inami.platform

import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JvmArtworkColorExtractorTest {
    @Test
    fun extractsOpaqueDominantColorFromFileUri() = runBlocking {
        val file = Files.createTempFile("inami-artwork", ".png").toFile()
        try {
            val image = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
            val graphics = image.createGraphics()
            graphics.color = Color(220, 40, 80)
            graphics.fillRect(0, 0, image.width, image.height)
            graphics.dispose()
            ImageIO.write(image, "png", file)

            assertEquals(0xFFDC2850L, JvmArtworkColorExtractor().colorFor(file.toURI().toString()))
        } finally {
            file.delete()
        }
    }

    @Test
    fun missingArtworkReturnsNull() = runBlocking {
        assertNull(JvmArtworkColorExtractor().colorFor("file:///missing/inami-artwork.png"))
    }
}
