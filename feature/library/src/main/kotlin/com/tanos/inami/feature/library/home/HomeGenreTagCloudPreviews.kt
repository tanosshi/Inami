package com.tanos.inami.feature.library.home

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.theme.ThemePresets

@Preview(name = "7 genres light", widthDp = 360, showBackground = true)
@Composable
private fun SevenGenresPreview() {
    InamiTheme(darkTheme = false, dynamicColor = false) {
        GenreCloudPreview(tags = previewGenreTags(7))
    }
}

@Preview(name = "10 genres narrow", widthDp = 300, showBackground = true)
@Composable
private fun TenGenresNarrowPreview() {
    InamiTheme(darkTheme = false, dynamicColor = false) {
        GenreCloudPreview(tags = previewGenreTags(10))
    }
}

@Preview(name = "18 genres dark", widthDp = 412, showBackground = true)
@Composable
private fun EighteenGenresDarkPreview() {
    InamiTheme(darkTheme = true, dynamicColor = false) {
        GenreCloudPreview(tags = previewGenreTags(18))
    }
}

@Preview(name = "30 genres long names", widthDp = 412, showBackground = true)
@Composable
private fun ThirtyGenresLongNamesPreview() {
    InamiTheme(darkTheme = false, dynamicColor = false) {
        GenreCloudPreview(tags = previewGenreTags(30, longNames = true))
    }
}

@Preview(name = "60 genres AMOLED", widthDp = 600, showBackground = true)
@Composable
private fun SixtyGenresAmoledPreview() {
    InamiTheme(
        preset = ThemePresets.default,
        darkTheme = true,
        useDynamicColor = false,
        amoledDark = true,
    ) {
        GenreCloudPreview(tags = previewGenreTags(60, dominantFirst = true))
    }
}

@Preview(name = "Large font", widthDp = 360, fontScale = 2f, showBackground = true)
@Composable
private fun GenreCloudLargeFontPreview() {
    InamiTheme(darkTheme = false, dynamicColor = false) {
        GenreCloudPreview(tags = previewGenreTags(60))
    }
}

@Preview(name = "RTL", widthDp = 412, locale = "ar", showBackground = true)
@Composable
private fun GenreCloudRtlPreview() {
    InamiTheme(darkTheme = false, dynamicColor = false) {
        GenreCloudPreview(tags = previewGenreTags(18))
    }
}

@Composable
private fun GenreCloudPreview(tags: List<GenreCloudTag>) {
    HomeGenreTagCloudSection(
        tags = tags,
        onGenreClick = {},
        onSeeAllClick = {},
        modifier = Modifier.padding(16.dp),
    )
}

private fun previewGenreTags(
    count: Int,
    dominantFirst: Boolean = false,
    longNames: Boolean = false,
): List<GenreCloudTag> {
    val names = listOf(
        "Alternative rock", "Ambient", "Art pop", "Blues", "Classical", "Dream pop",
        "Drum and bass", "Electronic", "Female vocalists", "Folk", "Funk", "Hip hop",
        "Indie", "Jazz", "K-pop", "Metal", "Neo soul", "Post-punk", "R&B", "Reggae",
        "Shoegaze", "Soul", "Soundtrack", "Synthwave", "Techno", "Trip hop",
        "Contemporary folk", "Experimental", "House", "Psychedelic rock",
    )
    return List(count) { index ->
        val score = if (dominantFirst && index == 0) 1f else 1f - index.toFloat() / count.coerceAtLeast(1)
        val baseName = names[index % names.size]
        val name = if (longNames && index % 7 == 0) "$baseName and contemporary influences" else baseName
        GenreCloudTag(
            stableId = "preview-$index",
            genreId = index.toLong(),
            name = if (index < names.size) name else "$name ${index / names.size + 1}",
            visualScore = score.coerceIn(0f, 1f),
            playCount = count - index,
            trackCount = count - index,
        )
    }
}
