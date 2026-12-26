package com.tanos.inami.data.aimusic

import android.content.Context
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.AiMusicBlocklist
import com.tanos.inami.data.AiMusicListPhase
import com.tanos.inami.data.AiMusicListState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AiArtist
import com.tanos.inami.model.AiMusicFilter
import com.tanos.inami.model.AiMusicList
import com.tanos.inami.network.http.ConnectivityMonitor
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
internal class AiMusicBlocklistImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    okHttpClient: OkHttpClient,
    settingsRepository: SettingsRepository,
    private val connectivity: ConnectivityMonitor,
    @ApplicationScope scope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : AiMusicBlocklist {
    private val client = okHttpClient.newBuilder().callTimeout(DOWNLOAD_TIMEOUT_S, TimeUnit.SECONDS).build()
    private val directory = File(context.filesDir, "ai-music")
    private val retries = MutableSharedFlow<AiMusicList>(extraBufferCapacity = 4)

    private val _filter = MutableStateFlow<AiMusicFilter?>(null)
    override val filter: StateFlow<AiMusicFilter?> = _filter.asStateFlow()

    private val _lists = MutableStateFlow<Map<AiMusicList, AiMusicListState>>(emptyMap())
    override val lists: StateFlow<Map<AiMusicList, AiMusicListState>> = _lists.asStateFlow()

    init {
        scope.launch(ioDispatcher) {
            settingsRepository.observeSettings()
                .map { Triple(it.aiMusic.activeLists, it.networking.isOffline, it.hideExplicitSongs) }
                .distinctUntilChanged()
                .collectLatest { (active, offline, hideExplicit) -> use(active, offline, hideExplicit) }
        }
    }

    override fun retry(list: AiMusicList) {
        retries.tryEmit(list)
    }

    /** Blocks with the copies already on the phone first; downloads replace them as they arrive. */
    private suspend fun use(active: Set<AiMusicList>, offline: Boolean, hideExplicit: Boolean) {
        AiMusicList.entries.filter { it !in active }.forEach { file(it).delete() }
        val loaded = active.associateWithTo(HashMap()) { saved(it) }
        _lists.value = loaded.mapValues { (list, artists) -> artists.toState(list) }
        _filter.value = loaded.toFilter(hideExplicit)
        if (offline) return
        val lock = Mutex()
        coroutineScope {
            active.filterNot(AiMusicList::bundled).forEach { list ->
                launch {
                    keepFresh(list) { artists ->
                        lock.withLock {
                            loaded[list] = artists
                            _filter.value = loaded.toFilter(hideExplicit)
                        }
                    }
                }
            }
        }
    }

    private suspend fun keepFresh(list: AiMusicList, onUpdated: suspend (List<AiArtist>) -> Unit) {
        while (true) {
            val saved = file(list)
            if (saved.exists()) delay((saved.lastModified() + UPDATE_EVERY_MS - System.currentTimeMillis()).coerceIn(0L, UPDATE_EVERY_MS))
            if (!connectivity.isConnected.value) {
                setPhase(list, AiMusicListPhase.WAITING_FOR_CONNECTION)
                connectivity.isConnected.first { it }
            }
            setPhase(list, AiMusicListPhase.DOWNLOADING)
            try {
                val artists = runInterruptible(ioDispatcher) { download(list) }
                onUpdated(artists)
                _lists.update { it + (list to artists.toState(list)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Couldn't download $list", error)
                setPhase(list, AiMusicListPhase.FAILED)
                withTimeoutOrNull(RETRY_AFTER_MS) { retries.first { it == list } }
            }
        }
    }

    private fun download(list: AiMusicList): List<AiArtist> {
        val request = Request.Builder()
            .url(AiMusicListFormats.url(list))
            .header("User-Agent", "Inami/${InamiConstants.APP_VERSION}")
            .build()
        val artists = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            AiMusicListFormats.parseDownload(list, response.body?.byteStream() ?: throw IOException("Empty answer"))
        }
        directory.mkdirs()
        val part = File(directory, "${list.name}.part")
        part.writeText(AiMusicListFormats.encode(artists))
        val target = file(list)
        if (!part.renameTo(target)) {
            target.delete()
            if (!part.renameTo(target)) throw IOException("Couldn't save $list")
        }
        return artists
    }

    /** The copy on the phone, or null without a readable one. */
    private fun saved(list: AiMusicList): List<AiArtist>? = try {
        when {
            list.bundled -> context.assets.open(BUNDLED_LIST).bufferedReader().useLines(AiMusicListFormats::decode)
            file(list).exists() -> file(list).useLines(block = AiMusicListFormats::decode)
            else -> null
        }
    } catch (error: IOException) {
        Log.w(TAG, "Couldn't read $list", error)
        file(list).delete()
        null
    }

    private fun file(list: AiMusicList) = File(directory, "${list.name}.tsv")

    private fun List<AiArtist>?.toState(list: AiMusicList) = AiMusicListState(
        artists = this?.size,
        updatedAtMs = if (this == null || list.bundled) null else file(list).lastModified(),
    )

    private fun Map<AiMusicList, List<AiArtist>?>.toFilter(hideExplicit: Boolean): AiMusicFilter {
        val artists = values.filterNotNull().flatten()
        return if (artists.isEmpty() && !hideExplicit) AiMusicFilter.Empty else AiMusicFilter(artists, hideExplicit)
    }

    private fun setPhase(list: AiMusicList, phase: AiMusicListPhase) {
        _lists.update { it + (list to (it[list] ?: AiMusicListState()).copy(phase = phase)) }
    }

    private companion object {
        const val TAG = "InamiAiMusic"
        const val BUNDLED_LIST = "ai-music/surasshu.tsv"
        const val DOWNLOAD_TIMEOUT_S = 90L
        const val UPDATE_EVERY_MS = 7L * 24 * 60 * 60 * 1000
        const val RETRY_AFTER_MS = 6L * 60 * 60 * 1000
    }
}
