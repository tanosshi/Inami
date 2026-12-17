package com.tanos.inami.provider.soulseek.chat

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

enum class MessageState { SENDING, SENT, FAILED, RECEIVED }

enum class CheckState { WAITING, ANSWERED, PASSED, FAILED }

data class ChatMessage(
    val id: Long,
    val peer: String,
    val timestamp: Long,
    val text: String,
    val outgoing: Boolean,
    val state: MessageState,
    val checkWord: String? = null,
    val checkState: CheckState? = null,
)

data class BackupMessage(val account: String, val peer: String, val timestamp: Long, val text: String, val outgoing: Boolean)

data class ChatThread(
    val peer: String,
    val lastAt: Long,
    val unread: Int,
    val preview: String,
    val outgoingPreview: Boolean,
    val pendingCheck: String?,
)

@Singleton
internal class SoulseekChatStore @Inject constructor(@ApplicationContext context: Context) {
    private val helper = Helper(context)
    private val versionFlow = MutableStateFlow(0L)

    val version: StateFlow<Long> = versionFlow.asStateFlow()

    fun insertIncoming(account: String, peer: String, serverId: Int, timestamp: Long, text: String, checkWord: String?): Long? {
        val db = helper.writableDatabase
        db.query(MESSAGES, arrayOf("_id"), "account=? AND server_id=?", arrayOf(account, serverId.toString()), null, null, null)
            .use { if (it.moveToFirst()) return null }
        val id = db.insert(
            MESSAGES,
            null,
            ContentValues().apply {
                put("account", account)
                put("peer", peer)
                put("server_id", serverId)
                put("timestamp", timestamp)
                put("text", text)
                put("outgoing", 0)
                put("state", MessageState.RECEIVED.name)
                put("check_word", checkWord)
                put("check_state", checkWord?.let { CheckState.WAITING.name })
            },
        )
        touchThread(db, account, peer, timestamp, unreadDelta = 1)
        bump()
        return id
    }

    fun insertOutgoing(account: String, peer: String, text: String): Long {
        val db = helper.writableDatabase
        val now = System.currentTimeMillis()
        val id = db.insert(
            MESSAGES,
            null,
            ContentValues().apply {
                put("account", account)
                put("peer", peer)
                put("timestamp", now)
                put("text", text)
                put("outgoing", 1)
                put("state", MessageState.SENDING.name)
            },
        )
        touchThread(db, account, peer, now, unreadDelta = 0)
        bump()
        return id
    }

    fun setState(id: Long, state: MessageState) {
        helper.writableDatabase.update(MESSAGES, ContentValues().apply { put("state", state.name) }, "_id=?", arrayOf(id.toString()))
        bump()
    }

    fun setCheckState(id: Long, state: CheckState) {
        helper.writableDatabase.update(MESSAGES, ContentValues().apply { put("check_state", state.name) }, "_id=?", arrayOf(id.toString()))
        bump()
    }

    fun openCheck(account: String, peer: String): ChatMessage? = helper.readableDatabase.query(
        MESSAGES,
        null,
        "account=? AND peer=? COLLATE NOCASE AND check_state IN (?, ?)",
        arrayOf(account, peer, CheckState.WAITING.name, CheckState.ANSWERED.name),
        null,
        null,
        "timestamp DESC",
        "1",
    ).use { if (it.moveToFirst()) it.toMessage() else null }

    fun markRead(account: String, peer: String) {
        helper.writableDatabase.update(
            THREADS,
            ContentValues().apply { put("unread", 0) },
            "account=? AND peer=?",
            arrayOf(account, peer),
        )
        bump()
    }

    fun clear(account: String, peer: String) {
        val db = helper.writableDatabase
        db.delete(MESSAGES, "account=? AND peer=?", arrayOf(account, peer))
        db.delete(THREADS, "account=? AND peer=?", arrayOf(account, peer))
        bump()
    }

    fun threads(account: String): List<ChatThread> = helper.readableDatabase.rawQuery(
        """
        SELECT t.peer, t.last_at, t.unread,
            (SELECT text FROM $MESSAGES m WHERE m.account = t.account AND m.peer = t.peer ORDER BY timestamp DESC LIMIT 1),
            (SELECT outgoing FROM $MESSAGES m WHERE m.account = t.account AND m.peer = t.peer ORDER BY timestamp DESC LIMIT 1),
            (SELECT check_word FROM $MESSAGES m WHERE m.account = t.account AND m.peer = t.peer
                AND m.check_state = '${CheckState.WAITING.name}' ORDER BY timestamp DESC LIMIT 1)
        FROM $THREADS t WHERE t.account = ? ORDER BY t.last_at DESC LIMIT $MAX_THREADS
        """.trimIndent(),
        arrayOf(account),
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    ChatThread(
                        peer = cursor.getString(0),
                        lastAt = cursor.getLong(1),
                        unread = cursor.getInt(2),
                        preview = cursor.getString(3).orEmpty(),
                        outgoingPreview = cursor.getInt(4) == 1,
                        pendingCheck = cursor.getString(5),
                    ),
                )
            }
        }
    }

    fun messages(account: String, peer: String): List<ChatMessage> = helper.readableDatabase.query(
        MESSAGES,
        null,
        "account=? AND peer=?",
        arrayOf(account, peer),
        null,
        null,
        "timestamp DESC, _id DESC",
        MAX_MESSAGES.toString(),
    ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toMessage()) }.asReversed() }

    fun unread(account: String): Int = helper.readableDatabase
        .rawQuery("SELECT COALESCE(SUM(unread), 0) FROM $THREADS WHERE account = ?", arrayOf(account))
        .use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun exportAll(): List<BackupMessage> = helper.readableDatabase.query(
        MESSAGES,
        arrayOf("account", "peer", "timestamp", "text", "outgoing"),
        null,
        null,
        null,
        null,
        "timestamp ASC",
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    BackupMessage(
                        account = cursor.getString(0),
                        peer = cursor.getString(1),
                        timestamp = cursor.getLong(2),
                        text = cursor.getString(3),
                        outgoing = cursor.getInt(4) == 1,
                    ),
                )
            }
        }
    }

    fun importAll(messages: List<BackupMessage>) {
        if (messages.isEmpty()) return
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            messages.forEach { message ->
                val exists = db.query(
                    MESSAGES,
                    arrayOf("_id"),
                    "account=? AND peer=? AND timestamp=? AND outgoing=? AND text=?",
                    arrayOf(message.account, message.peer, message.timestamp.toString(), if (message.outgoing) "1" else "0", message.text),
                    null,
                    null,
                    null,
                    "1",
                ).use { it.moveToFirst() }
                if (exists) return@forEach
                db.insert(
                    MESSAGES,
                    null,
                    ContentValues().apply {
                        put("account", message.account)
                        put("peer", message.peer)
                        put("timestamp", message.timestamp)
                        put("text", message.text)
                        put("outgoing", if (message.outgoing) 1 else 0)
                        put("state", if (message.outgoing) MessageState.SENT.name else MessageState.RECEIVED.name)
                    },
                )
                touchThread(db, message.account, message.peer, message.timestamp, unreadDelta = 0)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bump()
    }

    private fun touchThread(db: SQLiteDatabase, account: String, peer: String, at: Long, unreadDelta: Int) {
        db.execSQL(
            "INSERT OR IGNORE INTO $THREADS(account, peer, last_at, unread) VALUES(?, ?, ?, 0)",
            arrayOf<Any>(account, peer, at),
        )
        db.execSQL(
            "UPDATE $THREADS SET last_at = MAX(last_at, ?), unread = unread + ? WHERE account = ? AND peer = ?",
            arrayOf<Any>(at, unreadDelta, account, peer),
        )
    }

    private fun bump() = versionFlow.update { it + 1 }

    private fun Cursor.toMessage() = ChatMessage(
        id = getLong(getColumnIndexOrThrow("_id")),
        peer = getString(getColumnIndexOrThrow("peer")),
        timestamp = getLong(getColumnIndexOrThrow("timestamp")),
        text = getString(getColumnIndexOrThrow("text")),
        outgoing = getInt(getColumnIndexOrThrow("outgoing")) == 1,
        state = runCatching { MessageState.valueOf(getString(getColumnIndexOrThrow("state"))) }.getOrDefault(MessageState.SENT),
        checkWord = getString(getColumnIndexOrThrow("check_word")),
        checkState = getString(getColumnIndexOrThrow("check_state"))?.let { runCatching { CheckState.valueOf(it) }.getOrNull() },
    )

    private class Helper(context: Context) : SQLiteOpenHelper(context, "soulseek_chat.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE $MESSAGES(
                    _id INTEGER PRIMARY KEY AUTOINCREMENT,
                    account TEXT NOT NULL,
                    peer TEXT NOT NULL,
                    server_id INTEGER,
                    timestamp INTEGER NOT NULL,
                    text TEXT NOT NULL,
                    outgoing INTEGER NOT NULL,
                    state TEXT NOT NULL,
                    check_word TEXT,
                    check_state TEXT
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX idx_messages_thread ON $MESSAGES(account, peer, timestamp)")
            db.execSQL("CREATE INDEX idx_messages_server ON $MESSAGES(account, server_id)")
            db.execSQL(
                "CREATE TABLE $THREADS(account TEXT NOT NULL, peer TEXT NOT NULL, last_at INTEGER NOT NULL, " +
                    "unread INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(account, peer))",
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private companion object {
        const val MESSAGES = "messages"
        const val THREADS = "threads"
        const val MAX_THREADS = 300
        const val MAX_MESSAGES = 500
    }
}
