package com.tanos.inami.provider.scrapers.fetchers

import com.tanos.inami.common.LastFmLinks
import com.tanos.inami.data.metadata.sources.LastFmProfilePictureSource

internal class LastFmProfilePictures(private val browser: ProfilePictureBrowser) : LastFmProfilePictureSource {

    override suspend fun pictureUrl(username: String): String? {
        val profileUrl = LastFmLinks.user(username) ?: return null
        val page = browser.readPicture(profileUrl) as? BrowserPage.Loaded ?: return null
        return page.content.takeIf(String::isNotBlank)?.replace(PAGE_SIZE, "/i/u/$LARGE_SIZE/")
    }

    private companion object {
        val PAGE_SIZE = Regex("/i/u/avatar\\d+s/")

        /** The size user.getInfo hands out. */
        const val LARGE_SIZE = "300x300"
    }
}
