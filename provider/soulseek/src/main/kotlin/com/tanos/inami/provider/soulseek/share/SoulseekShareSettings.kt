package com.tanos.inami.provider.soulseek.share

import com.tanos.inami.data.FolderGrantHolder
import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class ShareFolderSource(val treeUri: String, val label: String)

data class SoulseekShareConfig(
    val sharingEnabled: Boolean = true,
    val folders: List<ShareFolderSource> = emptyList(),
    val shareDownloads: Boolean = false,
    val uploadSlots: Int = DEFAULT_SLOTS,
    val uploadSpeedKbps: Int = DEFAULT_SPEED_KBPS,
    val uploadOnMobileData: Boolean = false,
    val stayOnlineInBackground: Boolean = false,
    val wishlist: List<String> = emptyList(),
    val joinedRooms: List<String> = emptyList(),
    val blockedUsers: Set<String> = emptySet(),
    val excludedFiles: Set<String> = emptySet(),
    val includedFiles: Set<String> = emptySet(),
    val blockBots: Boolean = true,
    val limitRepeats: Boolean = true,
    val replayCacheMb: Int = 2048,
) {
    val hasSources: Boolean get() = folders.isNotEmpty() || shareDownloads

    companion object {
        const val DEFAULT_SLOTS = 2
        const val DEFAULT_SPEED_KBPS = 512
        const val MAX_WISHES = 10
        const val MIN_WISH_LENGTH = 3
    }
}

@Singleton
internal class SoulseekShareSettings @Inject constructor(@ApplicationContext context: Context) : FolderGrantHolder {
    private val prefs = context.getSharedPreferences("soulseek_sharing", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())

    val config: StateFlow<SoulseekShareConfig> = state.asStateFlow()

    override suspend fun holdsFolder(treeUri: String): Boolean = state.value.folders.any { it.treeUri == treeUri }

    fun update(transform: (SoulseekShareConfig) -> SoulseekShareConfig) {
        state.update(transform)
        write(state.value)
    }

    private fun read(): SoulseekShareConfig = SoulseekShareConfig(
        sharingEnabled = prefs.getBoolean(KEY_ENABLED, true),
        folders = runCatching {
            val array = JSONArray(prefs.getString(KEY_FOLDERS, "[]"))
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                ShareFolderSource(item.getString("uri"), item.getString("label"))
            }
        }.getOrDefault(emptyList()),
        shareDownloads = prefs.getBoolean(KEY_DOWNLOADS, false),
        uploadSlots = prefs.getInt(KEY_SLOTS, SoulseekShareConfig.DEFAULT_SLOTS),
        uploadSpeedKbps = prefs.getInt(KEY_SPEED, SoulseekShareConfig.DEFAULT_SPEED_KBPS),
        uploadOnMobileData = prefs.getBoolean(KEY_METERED, false),
        stayOnlineInBackground = prefs.getBoolean(KEY_BACKGROUND, false),
        wishlist = prefs.stringList(KEY_WISHLIST),
        joinedRooms = prefs.stringList(KEY_ROOMS),
        blockedUsers = prefs.stringList(KEY_BLOCKED).toSet(),
        excludedFiles = prefs.stringList(KEY_EXCLUDED).toSet(),
        includedFiles = prefs.stringList(KEY_INCLUDED).toSet(),
        blockBots = prefs.getBoolean(KEY_BLOCK_BOTS, true),
        limitRepeats = prefs.getBoolean(KEY_LIMIT_REPEATS, true),
        replayCacheMb = prefs.getInt(KEY_REPLAY_MB, 2048),
    )

    private fun write(config: SoulseekShareConfig) {
        prefs.edit {
            putBoolean(KEY_ENABLED, config.sharingEnabled)
            putString(
                KEY_FOLDERS,
                JSONArray().apply {
                    config.folders.forEach { put(JSONObject().put("uri", it.treeUri).put("label", it.label)) }
                }.toString(),
            )
            putBoolean(KEY_DOWNLOADS, config.shareDownloads)
            putInt(KEY_SLOTS, config.uploadSlots)
            putInt(KEY_SPEED, config.uploadSpeedKbps)
            putBoolean(KEY_METERED, config.uploadOnMobileData)
            putBoolean(KEY_BACKGROUND, config.stayOnlineInBackground)
            putString(KEY_WISHLIST, JSONArray(config.wishlist).toString())
            putString(KEY_ROOMS, JSONArray(config.joinedRooms).toString())
            putString(KEY_BLOCKED, JSONArray(config.blockedUsers.toList()).toString())
            putString(KEY_EXCLUDED, JSONArray(config.excludedFiles.toList()).toString())
            putString(KEY_INCLUDED, JSONArray(config.includedFiles.toList()).toString())
            putBoolean(KEY_BLOCK_BOTS, config.blockBots)
            putBoolean(KEY_LIMIT_REPEATS, config.limitRepeats)
            putInt(KEY_REPLAY_MB, config.replayCacheMb)
        }
    }

    private fun android.content.SharedPreferences.stringList(key: String): List<String> = runCatching {
        val array = JSONArray(getString(key, "[]"))
        List(array.length()) { array.getString(it) }
    }.getOrDefault(emptyList())

    private companion object {
        const val KEY_ENABLED = "sharing_enabled"
        const val KEY_FOLDERS = "folders"
        const val KEY_DOWNLOADS = "share_downloads"
        const val KEY_SLOTS = "upload_slots"
        const val KEY_SPEED = "upload_speed_kbps"
        const val KEY_METERED = "upload_on_metered"
        const val KEY_BACKGROUND = "stay_online_background"
        const val KEY_WISHLIST = "wishlist"
        const val KEY_ROOMS = "joined_rooms"
        const val KEY_BLOCKED = "blocked_users"
        const val KEY_EXCLUDED = "excluded_files"
        const val KEY_INCLUDED = "included_files"
        const val KEY_BLOCK_BOTS = "block_bots"
        const val KEY_LIMIT_REPEATS = "limit_repeats"
        const val KEY_REPLAY_MB = "replay_cache_mb"
    }
}
