package com.tanos.inami.data.impl

import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.SongRepository
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.database.SongDao
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SongRepositoryImpl @Inject constructor(
    private val songDao: SongDao,
    private val libraryRepository: LibraryRepository,
) : SongRepository {

    override fun observeSongs(): Flow<List<Song>> =
        songDao.observeAll().map { rows -> rows.map { it.toSong() } }

    override suspend fun refresh() {
        libraryRepository.rescan()
    }
}
