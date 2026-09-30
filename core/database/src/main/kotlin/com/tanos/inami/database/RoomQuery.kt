package com.tanos.inami.database

import androidx.room.RoomRawQuery
import androidx.sqlite.SQLiteStatement

fun roomRawQuery(sql: String, arguments: List<Any?> = emptyList()): RoomRawQuery =
    RoomRawQuery(sql) { statement ->
        arguments.forEachIndexed { index, value ->
            statement.bindValue(index + 1, value)
        }
    }

private fun SQLiteStatement.bindValue(index: Int, value: Any?) {
    when (value) {
        null -> bindNull(index)
        is ByteArray -> bindBlob(index, value)
        is Boolean -> bindBoolean(index, value)
        is Float -> bindFloat(index, value)
        is Double -> bindDouble(index, value)
        is Byte -> bindLong(index, value.toLong())
        is Short -> bindLong(index, value.toLong())
        is Int -> bindLong(index, value.toLong())
        is Long -> bindLong(index, value)
        is String -> bindText(index, value)
        else -> error("Unsupported Room query argument: ${value::class.simpleName}")
    }
}
