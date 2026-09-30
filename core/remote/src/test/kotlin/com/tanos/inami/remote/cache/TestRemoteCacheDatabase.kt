package com.tanos.inami.remote.cache

import android.content.Context
import androidx.room.Room
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers
import org.robolectric.RuntimeEnvironment

fun createTestRemoteCacheDatabase(directory: Path): InamiRemoteCacheDatabase {
    Files.createDirectories(directory)
    return Room.databaseBuilder(
        RuntimeEnvironment.getApplication(),
        InamiRemoteCacheDatabase::class.java,
        directory.resolve(InamiRemoteCacheDatabase.NAME).toString(),
    )
        .setQueryCoroutineContext(Dispatchers.IO)
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()
}
