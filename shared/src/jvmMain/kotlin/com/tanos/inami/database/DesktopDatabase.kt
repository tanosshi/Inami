package com.tanos.inami.database

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers

fun createDesktopInamiDatabase(databasePath: String): InamiDatabase =
    Room.databaseBuilder<InamiDatabase>(
        name = databasePath,
        factory = InamiDatabaseConstructor::initialize,
    )
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()
