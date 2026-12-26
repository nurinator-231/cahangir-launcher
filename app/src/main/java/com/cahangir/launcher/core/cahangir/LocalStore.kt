package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * One cached row. [data] is the full server document (every column the server sent is kept, even ones
 * this version doesn't know, so nothing is dropped when the row is pushed back). [pending] marks a local
 * change not yet acknowledged; [localVersion] increases with every local edit so an acknowledgement for
 * an older version never clears a newer edit. [syncError] parks a row the server rejected until it is
 * edited again. [firedAt] is local alarm state and is never synced.
 */
data class StoredRow(
    val entity: String,
    val id: String,
    val data: JsonObject,
    val pending: Boolean,
    val localVersion: Long,
    val serverRev: Long,
    val syncError: String? = null,
    val firedAt: Long? = null,
)

/** Durable storage primitive (SQLite on Android, a map in tests). Every write is atomic per call. */
interface RowDao {
    fun get(entity: String, id: String): StoredRow?
    fun list(entity: String): List<StoredRow>
    fun put(row: StoredRow)
    fun remove(entity: String, id: String)
    fun meta(key: String): String?
    fun setMeta(key: String, value: String?)
    fun <T> transaction(block: () -> T): T
}

/**
 * Local-first store: every edit is written here first (works offline) and becomes part of the durable
 * outbox ([pending] rows). The rules that prevent data loss live here and are unit-tested.
 */
class LocalStore(private val dao: RowDao, private val clock: () -> Long = System::currentTimeMillis) {

    companion object {
        /** Synced both ways. events (fixed commitments, the university timetable) and plan_blocks (planned work
         *  sessions) feed the schedule engine; the server has always stored them. birthdays, holidays and schedules
         *  (timetable versions) exist from server schema 6; a schema-5 server ignores them, so such rows stay
         *  pending ("waiting to sync") until the server is upgraded: nothing is lost. calendar_notes need schema 9. */
        val SYNCED = listOf("tasks", "reminders", "events", "plan_blocks", "birthdays", "holidays", "schedules", "goals", CalendarNotes.ENTITY)
        /** What [pendingCount] counts. Notes change nothing the server counts for the calendar, and a server that does not
         *  know them yet never acknowledges them: counted, one note would say "waiting to sync" for good. */
        private val COUNTED = SYNCED - CalendarNotes.ENTITY
        val READ_ONLY = listOf("memories")
        /** Never sent to the server. */
        private val LOCAL_KEYS = setOf("server_rev", "origin_device", "base_rev")
        const val CURSOR = "since_rev"
        val ID_PREFIX = mapOf("tasks" to "tsk", "reminders" to "rem", "events" to "evt", "plan_blocks" to "blk",
            "birthdays" to "bday", "holidays" to "hol", "schedules" to "sch", "goals" to "gol", CalendarNotes.ENTITY to "cnt")
        const val ENTITY_SET = "entity_set"
    }

    fun get(entity: String, id: String): StoredRow? = dao.get(entity, id)

    internal fun <T> daoTransaction(block: () -> T): T = dao.transaction(block)

    /** Live (non-deleted) rows. */
    fun list(entity: String): List<StoredRow> = dao.list(entity).filter { !it.data.flag("deleted") }

    fun pendingCount(): Int = COUNTED.sumOf { e -> dao.list(e).count { it.pending } }

    fun parkedCount(): Int = SYNCED.sumOf { e -> dao.list(e).count { it.pending && it.syncError != null } }

    var cursor: Long
        get() = dao.meta(CURSOR)?.toLongOrNull() ?: 0L
        set(value) = dao.setMeta(CURSOR, value.toString())

    /**
     * When this version syncs entity types an earlier version did not, rows of those types that changed before the
     * cursor would never arrive. Restart from 0 once; applying a delta never overwrites pending local edits, so a
     * full re-pull is safe. Returns true when a re-pull was scheduled.
     */
    fun ensureEntitySet(): Boolean {
        val signature = (SYNCED + READ_ONLY).joinToString(",")
        if (dao.meta(ENTITY_SET) == signature) return false
        dao.transaction { cursor = 0; dao.setMeta(ENTITY_SET, signature) }
        return true
    }

    /** Creates or edits a row locally (merge of [patch] into the current document). */
    fun saveLocal(entity: String, id: String, patch: JsonObject): StoredRow = dao.transaction {
        require(entity in SYNCED) { "$entity is read-only on this device" }
        val now = clock()
        val existing = dao.get(entity, id)
        val base = existing?.data ?: JsonObject(mapOf("id" to JsonPrimitive(id), "created_at" to JsonPrimitive(now), "deleted" to JsonPrimitive(0)))
        val merged = JsonObject(base + patch.filterKeys { it != "id" && it != "created_at" } + mapOf("updated_at" to JsonPrimitive(now)))
        val row = StoredRow(entity, id, merged, pending = true, localVersion = (existing?.localVersion ?: 0) + 1, serverRev = existing?.serverRev ?: 0, syncError = null, firedAt = existing?.firedAt)
        dao.put(row)
        row
    }

    /** Deletion is a tombstone so it reaches every device; it is removed locally only after the server acknowledged it. */
    fun deleteLocal(entity: String, id: String): StoredRow? {
        if (dao.get(entity, id) == null) return null
        return saveLocal(entity, id, JsonObject(mapOf("deleted" to JsonPrimitive(1))))
    }

    fun setFiredAt(entity: String, id: String, firedAt: Long?) = dao.transaction {
        dao.get(entity, id)?.let { dao.put(it.copy(firedAt = firedAt)) }
    }

    /** Rows to push (parked rows wait until the user edits them). [limit] bounds one request. */
    fun outbox(limit: Int): List<StoredRow> = SYNCED.flatMap { e -> dao.list(e).filter { it.pending && it.syncError == null } }.take(limit)

    /** Wire form of a pending row: the document plus base_rev (null for a row the server has never seen). */
    fun pushBody(row: StoredRow): JsonObject =
        JsonObject(row.data.filterKeys { it !in LOCAL_KEYS } + mapOf("base_rev" to if (row.serverRev > 0) JsonPrimitive(row.serverRev) else JsonNull))

    /**
     * The server stored [pushedVersion] of the row at revision [rev]. If the user edited the row again while
     * the request was in flight, it stays pending (its next push is based on [rev], so it fast-forwards).
     */
    fun ack(entity: String, id: String, rev: Long, pushedVersion: Long) {
        val row = dao.get(entity, id) ?: return
        if (row.localVersion == pushedVersion) {
            if (row.data.flag("deleted")) { dao.remove(entity, id); return } // acknowledged tombstone: nothing left to keep
            dao.put(row.copy(pending = false, serverRev = rev, syncError = null, data = row.data.with("server_rev" to rev)))
        } else {
            dao.put(row.copy(serverRev = rev))
        }
    }

    fun reject(entity: String, id: String, error: String, pushedVersion: Long) {
        val row = dao.get(entity, id) ?: return
        if (row.localVersion == pushedVersion) dao.put(row.copy(syncError = error.take(300)))
    }

    /**
     * A server row arrives. A local pending edit is never overwritten silently: it is kept and pushed again
     * (the server detects the concurrent edit and keeps both versions). [serverWonFor] is the pushed version
     * when the server rejected exactly that version in a conflict; then the server copy replaces it.
     * Returns true when the local cache changed.
     */
    fun applyRemote(entity: String, row: JsonObject, serverWonFor: Long? = null): Boolean {
        val id = row.str("id") ?: return false
        val rev = row.long("server_rev") ?: 0L
        val existing = dao.get(entity, id)
        if (existing != null && existing.pending) {
            if (serverWonFor == null || serverWonFor != existing.localVersion) {
                // Keep the local edit; remember the revision it now has to be based on only if we lost a conflict
                // on an older version (the newer local edit then wins by fast-forward, which is the user's latest intent).
                if (serverWonFor != null) dao.put(existing.copy(serverRev = rev))
                return false
            }
        }
        if (existing != null && !existing.pending && existing.serverRev >= rev && rev > 0) return false
        if (row.flag("deleted")) {
            if (existing == null) return false
            dao.remove(entity, id)
            return true
        }
        dao.put(StoredRow(entity, id, row, pending = false, localVersion = existing?.localVersion ?: 0, serverRev = rev, firedAt = existing?.firedAt))
        return true
    }

    /** Removes every cached row and the cursor (used after unpairing, never while rows are pending unless confirmed). */
    fun clearAll() = dao.transaction {
        for (e in SYNCED + READ_ONLY) for (r in dao.list(e)) dao.remove(e, r.id)
        dao.setMeta(CURSOR, null)
    }
}
