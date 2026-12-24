package com.tanos.inami.data.impl

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.SongInfoCode
import com.tanos.inami.database.SongInfoCodes
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SongInfoUpgradeTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `an existing library keeps its info and nothing is queued by the upgrade`() = runBlocking<Unit> {
        val file = context.getDatabasePath("upgrade.db").apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            old.createFromSchema(63)
            old.insertFilled("songs", "id" to 1L, "mediaUri" to "content://1", "title" to "One")
            old.insertFilled("songs", "id" to 2L, "mediaUri" to "content://2", "title" to "Two")
            old.insertFilled(
                "metadata_cache",
                "songId" to 1L, "lyrics" to "la la", "genres" to "Rock", "artworkUrl" to "", "enriched" to 1L,
            )
            old.insertFilled("provider_comments", "songId" to 1L, "provider" to "LAST_FM", "commentsJson" to "[{}]")
        }

        val db = Room.databaseBuilder(context, InamiDatabase::class.java, "upgrade.db").allowMainThreadQueries().build()
        try {
            assertEquals(
                SongInfoCodes(
                    covers = SongInfoCode.UNKNOWN,
                    lyrics = SongInfoCode.FOUND,
                    tags = SongInfoCode.FOUND,
                    artistPhotos = SongInfoCode.UNKNOWN,
                    comments = SongInfoCode.FOUND,
                ),
                db.songInfoDao().codes(1L),
            )
            assertEquals(listOf(false, true), db.songInfoDao().page(0L, 10).map { it.isNew })
            assertEquals("", db.metadataCacheDao().get(1L)?.editedFields)
        } finally {
            db.close()
        }
    }

    private fun SQLiteDatabase.createFromSchema(version: Int) {
        val schema = File("../database/schemas/${InamiDatabase::class.java.name}/$version.json")
        val database = JSONObject(schema.readText()).getJSONObject("database")
        fun run(sql: String, table: String) = execSQL(sql.replace("\${TABLE_NAME}", table).replace("\${VIEW_NAME}", table))
        val entities = database.getJSONArray("entities")
        for (index in 0 until entities.length()) {
            val entity = entities.getJSONObject(index)
            val table = entity.getString("tableName")
            run(entity.getString("createSql"), table)
            val indices = entity.optJSONArray("indices") ?: continue
            for (at in 0 until indices.length()) run(indices.getJSONObject(at).getString("createSql"), table)
        }
        val setup = database.getJSONArray("setupQueries")
        for (index in 0 until setup.length()) execSQL(setup.getString(index))
        this.version = version
    }

    /** Fills every required column nobody cares about here with an empty value. */
    private fun SQLiteDatabase.insertFilled(table: String, vararg values: Pair<String, Any>) {
        val row = ContentValues()
        rawQuery("PRAGMA table_info(`$table`)", null).use { columns ->
            while (columns.moveToNext()) {
                val required = columns.getInt(columns.getColumnIndexOrThrow("notnull")) == 1
                if (!required) continue
                val name = columns.getString(columns.getColumnIndexOrThrow("name"))
                if (columns.getString(columns.getColumnIndexOrThrow("type")) == "TEXT") row.put(name, "") else row.put(name, 0L)
            }
        }
        values.forEach { (name, value) -> if (value is Long) row.put(name, value) else row.put(name, value.toString()) }
        insertOrThrow(table, null, row)
    }
}
