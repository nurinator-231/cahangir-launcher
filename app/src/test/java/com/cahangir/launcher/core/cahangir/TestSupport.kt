package com.cahangir.launcher.core.cahangir

import java.security.MessageDigest

/** In-memory [RowDao] with the same transaction semantics as SQLite (all-or-nothing). */
class MemoryDao : RowDao {
    private var rows = LinkedHashMap<Pair<String, String>, StoredRow>()
    private var metaMap = HashMap<String, String>()
    private var depth = 0
    var failNextPut: Boolean = false

    override fun get(entity: String, id: String) = rows[entity to id]
    override fun list(entity: String) = rows.values.filter { it.entity == entity }
    override fun put(row: StoredRow) {
        if (failNextPut) { failNextPut = false; throw IllegalStateException("simulated process death") }
        rows[row.entity to row.id] = row
    }
    override fun remove(entity: String, id: String) { rows.remove(entity to id) }
    override fun meta(key: String) = metaMap[key]
    override fun setMeta(key: String, value: String?) { if (value == null) metaMap.remove(key) else metaMap[key] = value }
    override fun <T> transaction(block: () -> T): T {
        if (depth > 0) return block()
        val snapRows = LinkedHashMap(rows); val snapMeta = HashMap(metaMap)
        depth++
        try { return block() } catch (e: Throwable) { rows = snapRows; metaMap = snapMeta; throw e } finally { depth-- }
    }
}

object Res {
    fun text(path: String): String = (Res::class.java.classLoader!!.getResource(path) ?: error("missing test resource $path")).readText(Charsets.UTF_8)
    fun bytes(path: String): ByteArray = Res::class.java.classLoader!!.getResource(path)!!.readBytes()
    fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}
