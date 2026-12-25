package com.tanos.inami.data.internal

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.tanos.inami.model.LastFmAlbumPlayCount
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.ProfileUiState
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
internal class LastFmProfileCacheStore @Inject constructor(
    @ApplicationContext context: Context,
    private val httpClient: OkHttpClient,
) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val avatarDirectory = File(context.filesDir, AVATAR_DIRECTORY).apply { mkdirs() }

    fun read(username: String): CachedLastFmProfile? {
        val key = accountKey(username)
        val encoded = preferences.getString(PROFILE_KEY_PREFIX + key, null) ?: return null
        val snapshot = runCatching { json.decodeFromString<ProfileSnapshot>(encoded) }
            .getOrElse {
                preferences.edit().remove(PROFILE_KEY_PREFIX + key).apply()
                return null
            }
        if (!snapshot.username.equals(username, ignoreCase = true)) return null
        return snapshot.toCachedProfile()
    }

    fun write(
        username: String,
        state: ProfileUiState,
        remoteAvatarUrl: String?,
        localAvatarPath: String?,
    ) {
        val snapshot = ProfileSnapshot.from(
            state = state.copy(username = username, isLoggedIn = true),
            remoteAvatarUrl = remoteAvatarUrl,
            localAvatarPath = localAvatarPath?.takeIf(::isValidAvatarFile),
        )
        preferences.edit()
            .putString(PROFILE_KEY_PREFIX + accountKey(username), json.encodeToString(snapshot))
            .apply()
    }

    fun cacheAvatar(
        username: String,
        remoteAvatarUrl: String?,
        cachedRemoteAvatarUrl: String?,
        cachedLocalAvatarPath: String?,
    ): CachedLastFmAvatar {
        val previous = cachedLocalAvatarPath?.takeIf(::isValidAvatarFile)
        if (remoteAvatarUrl.isNullOrBlank()) {
            return CachedLastFmAvatar(previous, cachedRemoteAvatarUrl)
        }
        if (remoteAvatarUrl == cachedRemoteAvatarUrl && previous != null) {
            return CachedLastFmAvatar(previous, remoteAvatarUrl)
        }

        val finalFile = File(avatarDirectory, "${accountKey(username)}.img")
        val temporaryFile = File(avatarDirectory, "${accountKey(username)}.tmp")
        return runCatching {
            val request = Request.Builder().url(remoteAvatarUrl).get().build()
            httpClient.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "Avatar request failed with HTTP ${response.code}." }
                val body = checkNotNull(response.body) { "Avatar response was empty." }
                val length = body.contentLength()
                check(length in -1L..MAX_AVATAR_BYTES.toLong()) { "Avatar response was too large." }
                body.byteStream().use { input ->
                    FileOutputStream(temporaryFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var totalBytes = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            totalBytes += read
                            check(totalBytes <= MAX_AVATAR_BYTES) { "Avatar response was too large." }
                            output.write(buffer, 0, read)
                        }
                        check(totalBytes > 0) { "Avatar response was empty." }
                        output.fd.sync()
                    }
                }
            }
            check(BitmapFactory.decodeFile(temporaryFile.absolutePath) != null) {
                "Avatar response was not a decodable image."
            }
            replaceAtomically(temporaryFile, finalFile)
            CachedLastFmAvatar(finalFile.absolutePath, remoteAvatarUrl)
        }.getOrElse {
            temporaryFile.delete()
            // Without a saved copy the address still lets the screens load the picture themselves.
            CachedLastFmAvatar(previous, if (previous != null) cachedRemoteAvatarUrl else remoteAvatarUrl)
        }
    }

    fun clear(username: String) {
        val key = accountKey(username)
        preferences.edit().remove(PROFILE_KEY_PREFIX + key).apply()
        File(avatarDirectory, "$key.img").delete()
        File(avatarDirectory, "$key.tmp").delete()
        File(avatarDirectory, "$key.old").delete()
    }

    private fun ProfileSnapshot.toCachedProfile(): CachedLastFmProfile {
        val localPath = localAvatarPath?.takeIf(::isValidAvatarFile)
        val visibleAvatar = localPath?.let { Uri.fromFile(File(it)).toString() } ?: remoteAvatarUrl
        return CachedLastFmProfile(
            state = ProfileUiState(
                avatarUrl = visibleAvatar,
                username = username,
                realName = realName,
                scrobblesToday = scrobblesToday,
                totalScrobbles = totalScrobbles,
                artistCount = artistCount,
                albumCount = albumCount,
                trackCount = trackCount,
                recentTracks = recentTracks.map(RecentTrackSnapshot::toModel),
                topArtists = topArtists.map(ArtistSnapshot::toModel),
                topTracks = topTracks.map(TrackSnapshot::toModel),
                topAlbums = topAlbums.map(AlbumSnapshot::toModel),
                lastUpdatedEpochMillis = lastUpdatedEpochMillis,
                isLoggedIn = true,
            ),
            remoteAvatarUrl = remoteAvatarUrl,
            localAvatarPath = localPath,
        )
    }

    private fun replaceAtomically(temporaryFile: File, finalFile: File) {
        val backupFile = File(avatarDirectory, "${finalFile.nameWithoutExtension}.old")
        backupFile.delete()
        if (finalFile.exists()) check(finalFile.renameTo(backupFile)) { "Could not stage old avatar." }
        if (temporaryFile.renameTo(finalFile)) {
            backupFile.delete()
            return
        }
        backupFile.renameTo(finalFile)
        error("Could not replace cached avatar.")
    }

    private fun isValidAvatarFile(path: String): Boolean {
        val file = File(path)
        return file.isFile && file.length() > 0L && BitmapFactory.decodeFile(path) != null
    }

    private fun accountKey(username: String): String = MessageDigest.getInstance("SHA-256")
        .digest(username.trim().lowercase().toByteArray())
        .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        .take(24)

    private companion object {
        const val PREFERENCES_NAME = "lastfm_profile_cache"
        const val PROFILE_KEY_PREFIX = "profile_v1_"
        const val AVATAR_DIRECTORY = "lastfm_profile_avatars"
        const val MAX_AVATAR_BYTES = 5 * 1024 * 1024
        val json = Json { ignoreUnknownKeys = true }
    }
}

internal data class CachedLastFmProfile(
    val state: ProfileUiState,
    val remoteAvatarUrl: String?,
    val localAvatarPath: String?,
)

internal data class CachedLastFmAvatar(
    val localPath: String?,
    val remoteUrl: String?,
)

@Serializable
private data class ProfileSnapshot(
    val username: String,
    val realName: String,
    val remoteAvatarUrl: String?,
    val localAvatarPath: String?,
    val scrobblesToday: Int,
    val totalScrobbles: Long,
    val artistCount: Int,
    val albumCount: Int,
    val trackCount: Int,
    val recentTracks: List<RecentTrackSnapshot>,
    val topArtists: List<ArtistSnapshot>,
    val topTracks: List<TrackSnapshot>,
    val topAlbums: List<AlbumSnapshot>,
    val lastUpdatedEpochMillis: Long,
) {
    companion object {
        fun from(
            state: ProfileUiState,
            remoteAvatarUrl: String?,
            localAvatarPath: String?,
        ) = ProfileSnapshot(
            username = state.username,
            realName = state.realName,
            remoteAvatarUrl = remoteAvatarUrl,
            localAvatarPath = localAvatarPath,
            scrobblesToday = state.scrobblesToday,
            totalScrobbles = state.totalScrobbles,
            artistCount = state.artistCount,
            albumCount = state.albumCount,
            trackCount = state.trackCount,
            recentTracks = state.recentTracks.map(RecentTrackSnapshot::from),
            topArtists = state.topArtists.map(ArtistSnapshot::from),
            topTracks = state.topTracks.map(TrackSnapshot::from),
            topAlbums = state.topAlbums.map(AlbumSnapshot::from),
            lastUpdatedEpochMillis = state.lastUpdatedEpochMillis,
        )
    }
}

@Serializable
private data class RecentTrackSnapshot(
    val name: String,
    val artist: String,
    val album: String?,
    val artworkUrl: String?,
    val playedAtEpochSec: Long?,
    val isNowPlaying: Boolean,
) {
    fun toModel() = LastFmRecentTrack(name, artist, album, artworkUrl, playedAtEpochSec, isNowPlaying)

    companion object {
        fun from(value: LastFmRecentTrack) = RecentTrackSnapshot(
            value.name,
            value.artist,
            value.album,
            value.artworkUrl,
            value.playedAtEpochSec,
            value.isNowPlaying,
        )
    }
}

@Serializable
private data class ArtistSnapshot(val name: String, val playCount: Long, val artworkUrl: String?) {
    fun toModel() = LastFmArtistPlayCount(name, playCount, artworkUrl)

    companion object {
        fun from(value: LastFmArtistPlayCount) = ArtistSnapshot(value.name, value.playCount, value.artworkUrl)
    }
}

@Serializable
private data class TrackSnapshot(
    val name: String,
    val artist: String,
    val playCount: Long,
    val artworkUrl: String?,
) {
    fun toModel() = LastFmTrackPlayCount(name, artist, playCount, artworkUrl)

    companion object {
        fun from(value: LastFmTrackPlayCount) = TrackSnapshot(
            value.name,
            value.artist,
            value.playCount,
            value.artworkUrl,
        )
    }
}

@Serializable
private data class AlbumSnapshot(
    val name: String,
    val artist: String,
    val playCount: Long,
    val artworkUrl: String?,
) {
    fun toModel() = LastFmAlbumPlayCount(name, artist, playCount, artworkUrl)

    companion object {
        fun from(value: LastFmAlbumPlayCount) = AlbumSnapshot(
            value.name,
            value.artist,
            value.playCount,
            value.artworkUrl,
        )
    }
}
