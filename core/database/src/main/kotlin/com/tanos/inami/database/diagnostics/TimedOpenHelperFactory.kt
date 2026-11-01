package com.tanos.inami.database.diagnostics

import android.database.Cursor
import android.database.CursorWrapper
import android.database.sqlite.SQLiteTransactionListener
import android.os.CancellationSignal
import android.os.Looper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.SupportSQLiteQuery
import com.tanos.inami.common.diagnostics.DbQueryProfiler

/** Feeds [DbQueryProfiler]: every cursor is timed from query to close, every outermost transaction from begin to end. */
internal class TimedOpenHelperFactory(private val delegate: SupportSQLiteOpenHelper.Factory) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
        TimedOpenHelper(delegate.create(configuration))
}

private class TimedOpenHelper(private val delegate: SupportSQLiteOpenHelper) : SupportSQLiteOpenHelper by delegate {
    @Volatile
    private var wrapped: TimedDatabase? = null

    override val writableDatabase: SupportSQLiteDatabase get() = wrap(delegate.writableDatabase)

    override val readableDatabase: SupportSQLiteDatabase get() = wrap(delegate.readableDatabase)

    private fun wrap(database: SupportSQLiteDatabase): SupportSQLiteDatabase {
        wrapped?.takeIf { it.delegate === database }?.let { return it }
        return TimedDatabase(database).also { wrapped = it }
    }
}

private class TimedDatabase(val delegate: SupportSQLiteDatabase) : SupportSQLiteDatabase by delegate {
    private val transactionStart = ThreadLocal<LongArray>()

    override fun query(query: String): Cursor = timed(query) { delegate.query(query) }

    override fun query(query: String, bindArgs: Array<out Any?>): Cursor = timed(query) { delegate.query(query, bindArgs) }

    override fun query(query: SupportSQLiteQuery): Cursor = timed(query.sql) { delegate.query(query) }

    override fun query(query: SupportSQLiteQuery, cancellationSignal: CancellationSignal?): Cursor =
        timed(query.sql) { delegate.query(query, cancellationSignal) }

    override fun beginTransaction() {
        delegate.beginTransaction()
        enterTransaction()
    }

    override fun beginTransactionNonExclusive() {
        delegate.beginTransactionNonExclusive()
        enterTransaction()
    }

    override fun beginTransactionWithListener(transactionListener: SQLiteTransactionListener) {
        delegate.beginTransactionWithListener(transactionListener)
        enterTransaction()
    }

    override fun beginTransactionWithListenerNonExclusive(transactionListener: SQLiteTransactionListener) {
        delegate.beginTransactionWithListenerNonExclusive(transactionListener)
        enterTransaction()
    }

    override fun endTransaction() {
        try {
            delegate.endTransaction()
        } finally {
            exitTransaction()
        }
    }

    /** [0] = nesting depth, [1] = start of the outermost transaction. */
    private fun enterTransaction() {
        val state = transactionStart.get() ?: LongArray(2).also(transactionStart::set)
        if (state[0]++ == 0L) state[1] = System.nanoTime()
    }

    private fun exitTransaction() {
        val state = transactionStart.get() ?: return
        if (state[0] == 0L) return
        if (--state[0] == 0L) DbQueryProfiler.recordTransaction(System.nanoTime() - state[1], isMainThread())
    }

    private inline fun timed(sql: String, open: () -> Cursor): Cursor {
        val start = System.nanoTime()
        val onMain = isMainThread()
        return TimedCursor(open(), sql, start, onMain)
    }
}

private class TimedCursor(
    cursor: Cursor,
    private val sql: String,
    private val startNs: Long,
    private val onMainThread: Boolean,
) : CursorWrapper(cursor) {
    private var recorded = false

    override fun close() {
        val rows = position.coerceAtLeast(0)
        super.close()
        if (recorded) return
        recorded = true
        DbQueryProfiler.recordQuery(sql, System.nanoTime() - startNs, rows, onMainThread)
    }
}

private fun isMainThread(): Boolean = Looper.getMainLooper().isCurrentThread
