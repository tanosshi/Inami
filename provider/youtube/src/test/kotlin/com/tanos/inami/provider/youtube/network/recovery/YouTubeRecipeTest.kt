package com.tanos.inami.provider.youtube.network.recovery

import com.tanos.inami.provider.youtube.network.newpipe.BUNDLED_RECIPE
import com.tanos.inami.provider.youtube.network.newpipe.YouTubeRecipe
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class YouTubeRecipeTest {
    private val published = File("../../streaming/youtube-clients.json").readText()

    @Test
    fun `the published file is the list the app ships`() {
        assertEquals(BUNDLED_RECIPE, YouTubeRecipe.parse(published))
        assertEquals(BUNDLED_RECIPE, YouTubeRecipe.parse(BUNDLED_RECIPE.encode()))
    }

    @Test
    fun `a list with anything unusable in it is refused as a whole`() {
        assertNull(YouTubeRecipe.parse("not json"))
        assertNull(YouTubeRecipe.parse(published.replace("\"schema\": 1", "\"schema\": 2")))
        assertNull(YouTubeRecipe.parse("""{"schema":1,"revision":5,"clients":[]}"""))
        assertNull("one app listed twice in the same version", YouTubeRecipe.parse(published.replace("0.130.3", "0.147.945")))
        assertNull(YouTubeRecipe.parse(published.replace("0.147.945\",", "0.147.945\\nHost: evil\",")))
        assertNull(YouTubeRecipe.parse(published.replace("\"version\": \"0.147.945\",", "")))
    }

    @Test
    fun `an adopted list survives a restart and a turned down one stays away`() = runBlocking {
        val newer = published.replace("${BUNDLED_RECIPE.revision}", "${BUNDLED_RECIPE.revision + 1}")
        val first = store(newer)
        val recipe = first.newer()
        assertNotNull(recipe)
        assertEquals(BUNDLED_RECIPE, first.current)

        first.adopt(recipe!!)
        assertEquals(recipe, store(newer).current)
        assertNull(store(newer).newer())

        first.adopt(BUNDLED_RECIPE)
        first.turnDown(recipe)
        assertEquals(BUNDLED_RECIPE, store(newer).current)
        assertNull(store(newer).newer())
    }

    private fun store(answer: String): YouTubeRecipeStore {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("")
                .body(answer.toResponseBody()).build()
        }.build()
        return YouTubeRecipeStore(RuntimeEnvironment.getApplication(), http, Dispatchers.IO)
    }
}
