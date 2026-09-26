package com.tanos.inami.remote.android

import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.remote.host.RemotePlaylistRevisions
import javax.inject.Inject
import javax.inject.Singleton

/** The shared playlist revisions, as the one instance the Android host's classes share. */
@Singleton
class AndroidPlaylistRevisions @Inject constructor(dao: PlaylistDao) : RemotePlaylistRevisions(dao)
