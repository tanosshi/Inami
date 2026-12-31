package com.tanos.inami.provider.youtube.network.recovery

import android.content.Context
import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.network.http.HttpOriginTag
import com.tanos.inami.provider.youtube.network.newpipe.BUNDLED_RECIPE
import com.tanos.inami.provider.youtube.network.newpipe.YouTubeRecipe
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request

/** The recipe in use, and the published one it can be replaced with. Only a recipe that was tested is ever adopted. */
@Singleton
class YouTubeRecipeStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    @Volatile
    private var loaded: YouTubeRecipe? = null

    internal val current: YouTubeRecipe
        get() = loaded ?: synchronized(this) { loaded ?: load().also { loaded = it } }

    val lastCheckMs: Long get() = prefs.getLong(KEY_CHECKED_AT, 0L)

    /** The published recipe when it is newer than the one in use and was not turned down before. */
    internal suspend fun newer(): YouTubeRecipe? {
        val text = runInterruptible(ioDispatcher) { download() }
        prefs.edit().putLong(KEY_CHECKED_AT, System.currentTimeMillis()).apply()
        if (text == null) return null
        val recipe = YouTubeRecipe.parse(text)
        if (recipe == null) Log.w(TAG, "The published YouTube recipe is not one this version understands")
        return recipe?.takeIf { it.revision > current.revision && it.revision != prefs.getLong(KEY_TURNED_DOWN, 0L) }
    }

    @Synchronized
    internal fun adopt(recipe: YouTubeRecipe) {
        prefs.edit().apply {
            if (recipe.revision == BUNDLED_RECIPE.revision) remove(KEY_RECIPE) else putString(KEY_RECIPE, recipe.encode())
        }.apply()
        loaded = recipe
        Log.i(TAG, "Using YouTube recipe ${recipe.revision}: ${recipe.clients.joinToString { it.clientName }}")
    }

    internal fun turnDown(recipe: YouTubeRecipe) = prefs.edit().putLong(KEY_TURNED_DOWN, recipe.revision).apply()

    /** An app update can ship a newer recipe than the one downloaded before it. */
    private fun load(): YouTubeRecipe =
        prefs.getString(KEY_RECIPE, null)?.let(YouTubeRecipe::parse)?.takeIf { it.revision > BUNDLED_RECIPE.revision } ?: BUNDLED_RECIPE

    /** Null when GitHub has no such file; throws only when it could not be asked. */
    private fun download(): String? {
        val request = Request.Builder()
            .url(ADDRESS)
            .tag(HttpOriginTag::class.java, HttpOriginTag("YouTubeRecipeStore.download", "provider.youtube"))
            .build()
        return client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful || !response.request.url.isHttps) throw IOException("YouTube recipe: HTTP ${response.code}")
            val source = response.body?.source() ?: throw IOException("YouTube recipe: empty answer")
            if (source.request(MAX_BYTES + 1)) throw IOException("YouTube recipe: too large")
            source.readUtf8()
        }
    }

    private companion object {
        const val TAG = "YouTubeRecipe"
        const val ADDRESS = "https://raw.githubusercontent.com/tanosshi/inami/main/streaming/youtube-clients.json"
        const val MAX_BYTES = 32L * 1024
        const val PREFS = "inami_youtube_recipe"
        const val KEY_RECIPE = "recipe"
        const val KEY_CHECKED_AT = "checkedAt"
        const val KEY_TURNED_DOWN = "turnedDown"
    }
}
