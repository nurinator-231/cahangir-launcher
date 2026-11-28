package com.cahangir.launcher.data.cahangir

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.cahangir.launcher.core.cahangir.CahangirJson
import com.cahangir.launcher.core.cahangir.RowDao
import com.cahangir.launcher.core.cahangir.StoredRow
import kotlinx.serialization.json.JsonObject

/**
 * SQLite storage for [com.cahangir.launcher.core.cahangir.LocalStore] (platform SQLite, no ORM).
 * One table of JSON documents keyed by (entity, id) keeps every server column, so a newer server
 * schema never loses fields here. WAL journal; the database lives in the app's private storage and
 * is excluded from backups. Opened lazily on first use, never on the main thread.
 */
class SqliteRowDao(context: Context) : RowDao {
    private val helper = object : SQLiteOpenHelper(context.applicationContext, "cahangir_cache.db", null, 1) {
        override fun onConfigure(db: SQLiteDatabase) { db.enableWriteAheadLogging() }
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE rows (entity TEXT NOT NULL, id TEXT NOT NULL, data TEXT NOT NULL, pending INTEGER NOT NULL, " +
                    "local_version INTEGER NOT NULL, server_rev INTEGER NOT NULL, sync_error TEXT, fired_at INTEGER, PRIMARY KEY (entity, id));"
            )
            db.execSQL("CREATE INDEX idx_rows_pending ON rows(pending);")
            db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
    private val db: SQLiteDatabase by lazy { helper.writableDatabase }

    private fun Cursor.row() = StoredRow(
        entity = getString(0), id = getString(1), data = CahangirJson.parseToJsonElement(getString(2)) as JsonObject,
        pending = getInt(3) != 0, localVersion = getLong(4), serverRev = getLong(5),
        syncError = if (isNull(6)) null else getString(6), firedAt = if (isNull(7)) null else getLong(7),
    )

    private val cols = arrayOf("entity", "id", "data", "pending", "local_version", "server_rev", "sync_error", "fired_at")

    override fun get(entity: String, id: String): StoredRow? =
        db.query("rows", cols, "entity = ? AND id = ?", arrayOf(entity, id), null, null, null).use { if (it.moveToFirst()) it.row() else null }

    override fun list(entity: String): List<StoredRow> =
        db.query("rows", cols, "entity = ?", arrayOf(entity), null, null, null).use { c -> buildList { while (c.moveToNext()) add(c.row()) } }

    override fun put(row: StoredRow) {
        val v = ContentValues().apply {
            put("entity", row.entity); put("id", row.id); put("data", row.data.toString()); put("pending", if (row.pending) 1 else 0)
            put("local_version", row.localVersion); put("server_rev", row.serverRev); put("sync_error", row.syncError); put("fired_at", row.firedAt)
        }
        db.insertWithOnConflict("rows", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun remove(entity: String, id: String) { db.delete("rows", "entity = ? AND id = ?", arrayOf(entity, id)) }

    override fun meta(key: String): String? = db.query("meta", arrayOf("value"), "key = ?", arrayOf(key), null, null, null).use { if (it.moveToFirst()) it.getString(0) else null }

    override fun setMeta(key: String, value: String?) {
        if (value == null) db.delete("meta", "key = ?", arrayOf(key))
        else db.insertWithOnConflict("meta", null, ContentValues().apply { put("key", key); put("value", value) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun <T> transaction(block: () -> T): T {
        db.beginTransaction()
        try {
            val r = block()
            db.setTransactionSuccessful()
            return r
        } finally {
            db.endTransaction()
        }
    }
}
