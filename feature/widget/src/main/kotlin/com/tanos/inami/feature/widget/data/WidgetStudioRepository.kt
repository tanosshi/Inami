package com.tanos.inami.feature.widget.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetFamily
import com.tanos.inami.feature.widget.model.WidgetLayout
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.model.WidgetStyle
import com.tanos.inami.feature.widget.model.newStyleId
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.plus
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WidgetStudioRepository @Inject constructor(
    @ApplicationContext context: Context,
    @ApplicationScope scope: CoroutineScope,
) {
    private val store: DataStore<WidgetStudioState> = DataStoreFactory.create(
        serializer = WidgetStudioStateSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler { WidgetStudioState() },
        scope = scope + Dispatchers.IO,
        produceFile = { context.dataStoreFile(FILE_NAME) },
    )

    val state: Flow<WidgetStudioState> = store.data

    val instances: Flow<Map<Int, WidgetStyle>> = store.data.map { it.instances }.distinctUntilChanged()

    val settings: Flow<WidgetStudioSettings> = store.data.map { it.settings }.distinctUntilChanged()

    suspend fun snapshot(): WidgetStudioState = store.data.first()

    suspend fun styleFor(appWidgetId: Int, family: WidgetFamily): WidgetStyle =
        snapshot().instances[appWidgetId] ?: assignDefault(appWidgetId, family)

    suspend fun ensureInstances(widgets: Map<Int, WidgetFamily>): Boolean {
        var changed = false
        store.updateData { state ->
            val missing = widgets.filterKeys { it !in state.instances }
            if (missing.isEmpty()) return@updateData state
            changed = true
            state.copy(instances = state.instances + missing.mapValues { (id, family) -> defaultStyle(id, family) })
        }
        return changed
    }

    suspend fun setInstanceStyle(appWidgetId: Int, style: WidgetStyle) {
        store.updateData { state ->
            val stamped = style.copy(id = instanceStyleId(appWidgetId), updatedAt = System.currentTimeMillis())
            state.copy(instances = state.instances + (appWidgetId to stamped))
        }
    }

    suspend fun updateInstance(appWidgetId: Int, transform: (WidgetStyle) -> WidgetStyle) {
        store.updateData { state ->
            val current = state.instances[appWidgetId] ?: return@updateData state
            state.copy(instances = state.instances + (appWidgetId to transform(current).copy(updatedAt = System.currentTimeMillis())))
        }
    }

    suspend fun removeInstances(appWidgetIds: Collection<Int>) {
        if (appWidgetIds.isEmpty()) return
        store.updateData { state ->
            val removed = appWidgetIds.mapNotNull { id -> state.instances[id] }
            val now = System.currentTimeMillis()
            state.copy(
                instances = state.instances - appWidgetIds.toSet(),
                trash = (removed.map { TrashedStyle(it.copy(id = newStyleId()), now, fromWidget = true) } + state.trash).pruned(now),
            )
        }
    }

    suspend fun retainInstances(liveIds: Set<Int>) {
        val stale = snapshot().instances.keys - liveIds
        if (stale.isNotEmpty()) removeInstances(stale)
    }

    suspend fun savePreset(style: WidgetStyle): WidgetStyle {
        val saved = style.copy(
            id = if (WidgetPresets.isBuiltIn(style.id) || style.id.startsWith(INSTANCE_PREFIX)) newStyleId() else style.id,
            updatedAt = System.currentTimeMillis(),
        )
        store.updateData { state ->
            val index = state.presets.indexOfFirst { it.id == saved.id }
            val presets = if (index >= 0) state.presets.toMutableList().apply { set(index, saved) } else listOf(saved) + state.presets
            state.copy(presets = presets)
        }
        return saved
    }

    suspend fun deletePreset(id: String) {
        store.updateData { state ->
            val preset = state.presets.firstOrNull { it.id == id } ?: return@updateData state
            val now = System.currentTimeMillis()
            state.copy(
                presets = state.presets.filterNot { it.id == id },
                trash = (listOf(TrashedStyle(preset, now, fromWidget = false)) + state.trash).pruned(now),
            )
        }
    }

    suspend fun restore(styleId: String) {
        store.updateData { state ->
            val item = state.trash.firstOrNull { it.style.id == styleId } ?: return@updateData state
            state.copy(
                presets = listOf(item.style.copy(updatedAt = System.currentTimeMillis())) + state.presets.filterNot { it.id == styleId },
                trash = state.trash - item,
            )
        }
    }

    suspend fun deleteForever(styleId: String) {
        store.updateData { state -> state.copy(trash = state.trash.filterNot { it.style.id == styleId }) }
    }

    suspend fun emptyTrash() {
        store.updateData { state -> state.copy(trash = emptyList()) }
    }

    /** Saved styles from a backup replace those with the same id; the rest stay. The options are taken as they are. */
    suspend fun restoreBackup(presets: List<WidgetStyle>, settings: WidgetStudioSettings) {
        store.updateData { state ->
            val incoming = presets.mapTo(HashSet(), WidgetStyle::id)
            state.copy(presets = presets + state.presets.filterNot { it.id in incoming }, settings = settings)
        }
    }

    suspend fun updateSettings(transform: (WidgetStudioSettings) -> WidgetStudioSettings) {
        store.updateData { state -> state.copy(settings = transform(state.settings)) }
    }

    suspend fun saveLastSnapshot(snapshot: NowPlayingSnapshot) {
        store.updateData { state ->
            if (state.lastSnapshot == snapshot) state else state.copy(lastSnapshot = snapshot)
        }
    }

    suspend fun markPreviewsPublished(version: Int) {
        store.updateData { state -> state.copy(previewsVersion = version) }
    }

    private suspend fun assignDefault(appWidgetId: Int, family: WidgetFamily): WidgetStyle {
        ensureInstances(mapOf(appWidgetId to family))
        return snapshot().instances[appWidgetId] ?: defaultStyle(appWidgetId, family)
    }

    private fun defaultStyle(appWidgetId: Int, family: WidgetFamily): WidgetStyle =
        WidgetPresets.defaultFor(family.defaultLayout()).copy(id = instanceStyleId(appWidgetId), name = "")

    private fun List<TrashedStyle>.pruned(now: Long): List<TrashedStyle> =
        filter { now - it.deletedAt < TRASH_RETENTION_MS }.take(TRASH_LIMIT)

    companion object {
        private const val FILE_NAME = "widget_studio.json"
        private const val INSTANCE_PREFIX = "widget:"
        private const val TRASH_LIMIT = 50
        private val TRASH_RETENTION_MS = TimeUnit.DAYS.toMillis(30)

        fun instanceStyleId(appWidgetId: Int): String = INSTANCE_PREFIX + appWidgetId
    }
}

fun WidgetFamily.defaultLayout(): WidgetLayout = when (this) {
    WidgetFamily.SQUARE -> WidgetLayout.DISC
    WidgetFamily.WIDE -> WidgetLayout.COMPACT
    WidgetFamily.LARGE -> WidgetLayout.PIXEL
    WidgetFamily.TALL -> WidgetLayout.QUEUE
}
