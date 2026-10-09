package com.tanos.inami.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeVideoIdsTest {
    @Test
    fun `reads ids from every youtube url shape`() {
        mapOf(
            "https://www.youtube.com/watch?v=dB1mlwkZnXk" to "dB1mlwkZnXk",
            "https://music.youtube.com/watch?v=arWaj2OlQkU&list=RDAMVM" to "arWaj2OlQkU",
            "https://m.youtube.com/watch?feature=share&v=0Szr5Dcwn4Y" to "0Szr5Dcwn4Y",
            "https://youtu.be/0Szr5Dcwn4Y?si=abc" to "0Szr5Dcwn4Y",
            "https://www.youtube.com/shorts/arWaj2OlQkU" to "arWaj2OlQkU",
            "https://www.youtube-nocookie.com/embed/dB1mlwkZnXk" to "dB1mlwkZnXk",
        ).forEach { (url, id) -> assertEquals(url, id, youtubeVideoIdOf(url)) }
    }

    @Test
    fun `ignores urls without a video`() {
        assertNull(youtubeVideoIdOf("https://soundcloud.com/artist/passion"))
        assertNull(youtubeVideoIdOf("https://www.youtube.com/playlist?list=PL123"))
        assertNull(youtubeVideoIdOf("https://www.youtube.com/watch?v=short"))
        assertNull(youtubeVideoIdOf("not a url"))
    }
}
