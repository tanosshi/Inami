package com.tanos.inami.database

import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.Dispatchers
import org.robolectric.RuntimeEnvironment

fun createTestInamiDatabase(path: String): InamiDatabase = Room.databaseBuilder(
    RuntimeEnvironment.getApplication(), InamiDatabase::class.java, path,
)
    .setQueryCoroutineContext(Dispatchers.IO)
    .addMigrations(*ALL_MIGRATIONS)
    .build()
