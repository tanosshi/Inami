package com.tanos.inami.feature.library.home

import com.tanos.inami.model.Genre
import com.tanos.inami.model.GenrePlayCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreCloudTest {
    @Test
    fun `invalid and duplicate names do not inflate visibility threshold`() {
        val genres = listOf(
            genre(1, "Rock"), genre(2, "rock"), genre(3, "Jazz"), genre(4, "Ambient"),
            genre(5, "Metal"), genre(6, "Folk"), genre(7, "Soul"), genre(8, "unknown"), genre(9, " "),
        )

        assertEquals(6, buildHomeGenreCloudTags(genres, emptyList()).size)
        assertEquals(0, visibleHomeGenreCount(6))
        assertEquals(7, visibleHomeGenreCount(7))
    }

    @Test
    fun `weights are bounded ordered and use track fallback`() {
        val genres = (1L..8L).map { genre(it, "Genre $it", trackCount = it.toInt()) }
        val tags = buildHomeGenreCloudTags(
            genres,
            listOf(GenrePlayCount("Genre 1", 100), GenrePlayCount("Genre 2", 10)),
        )

        assertEquals("Genre 1", tags.first().name)
        assertTrue(tags.all { it.visualScore in 0f..1f })
        assertTrue(tags.zipWithNext().all { (first, second) -> first.visualScore >= second.visualScore })
    }

    @Test
    fun `count font and height policies stay bounded`() {
        assertEquals(42, visibleHomeGenreCount(100))
        assertEquals(14, visibleHomeGenreCount(100, fontScale = 2f))
        val range = genreCloudFontRange(tagCount = 42, availableWidthDp = 320)
        val small = genreCloudFontSizeSp(0f, 4, range)
        val large = genreCloudFontSizeSp(1f, 4, range)
        assertTrue(small in range)
        assertTrue(large in range)
        assertTrue(large > small)
        assertTrue(genreCloudHeightDp(42, 320, landscape = false, fontScale = 1f) in 400..500)
    }

    @Test
    fun `packed cloud is deterministic and has no overlaps`() {
        val sizes = List(18) { index -> CloudTagSize(width = 48 + index * 3, height = 48) }
        val first = packGenreCloud(width = 800, height = 360, sizes = sizes, gap = 5, edge = 10)
        val second = packGenreCloud(width = 800, height = 360, sizes = sizes, gap = 5, edge = 10)

        assertEquals(sizes.size, first.size)
        assertEquals(first, second)
        first.forEachIndexed { index, position ->
            val size = sizes[index]
            first.drop(index + 1).forEachIndexed { offset, other ->
                val otherSize = sizes[index + offset + 1]
                assertTrue(
                    position.x + size.width + 5 <= other.x || other.x + otherSize.width + 5 <= position.x ||
                        position.y + size.height + 5 <= other.y || other.y + otherSize.height + 5 <= position.y,
                )
            }
        }
    }

    @Test
    fun `wide and narrow clouds keep every tag inside the layout without becoming uniform rows`() {
        for (width in listOf(320, 900)) {
            val sizes = List(24) { index -> CloudTagSize(60 + index % 5 * 18, 48) }
            val layout = layoutGenreCloud(width, 180, sizes, gap = 5, edge = 10)
            assertEquals(sizes.size, layout.positions.size)
            assertTrue(layout.positions.map { it.y }.distinct().size > 8)
            layout.positions.forEachIndexed { index, position ->
                val size = sizes[index]
                assertTrue(position.x >= 10 && position.x + size.width <= width - 10)
                assertTrue(position.y >= 10 && position.y + size.height <= layout.height - 10)
                for (otherIndex in 0 until index) {
                    val other = layout.positions[otherIndex]
                    val otherSize = sizes[otherIndex]
                    assertTrue(position.x >= other.x + otherSize.width + 5 ||
                        position.x + size.width + 5 <= other.x ||
                        position.y >= other.y + otherSize.height + 5 ||
                        position.y + size.height + 5 <= other.y)
                }
            }
        }
    }

    private fun genre(id: Long, name: String, trackCount: Int = 1) = Genre(id, name, trackCount)
}
