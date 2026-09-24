package com.tanos.inami.remote.cache

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers

/** Disposable mirror under app data; this file is separate from the local library and its backups. */
fun createDesktopRemoteCacheDatabase(appDataDirectory: Path): InamiRemoteCacheDatabase {
    Files.createDirectories(appDataDirectory)
    return Room.databaseBuilder<InamiRemoteCacheDatabase>(
        name = appDataDirectory.resolve(InamiRemoteCacheDatabase.NAME).toString(),
        factory = InamiRemoteCacheDatabaseConstructor::initialize,
    ).setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO)
        .fallbackToDestructiveMigration(dropAllTables = true).build()
}
