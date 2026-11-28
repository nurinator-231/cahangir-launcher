package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Sync protocol v2 client (see the contract's sync_semantics). Pure: runs against [LocalStore] and
 * [CahangirApi], so it is unit-tested with fakes and integration-tested against the real backend.
 *
 * Order per response: acknowledgements first, then rejected items, then the delta (with server-won
 * conflicts), then the cursor, all in one store transaction, so a process killed at any point leaves the
 * store consistent: unacknowledged rows simply stay pending and are pushed again (the server treats
 * identical pushes as no-ops).
 */
class SyncEngine(private val store: LocalStore, private val api: CahangirApi, private val deviceId: String) {

    data class Report(var pushed: Int = 0, var received: Int = 0, var conflicts: Int = 0, var rejected: Int = 0, var pages: Int = 0, var serverRev: Long = 0)

    companion object {
        const val PUSH_BATCH = 500
        const val MAX_ROUNDS = 200
        val PULLED = LocalStore.SYNCED + LocalStore.READ_ONLY
    }

    /** Throws [ApiError] on failure; everything acknowledged before the failure stays acknowledged. */
    fun run(): Report {
        val report = Report()
        var rounds = 0
        while (rounds++ < MAX_ROUNDS) {
            val batch = store.outbox(PUSH_BATCH)
            val pushedVersions = batch.associate { (it.entity to it.id) to it.localVersion }
            val body = JsonObject(buildMap {
                put("device_id", JsonPrimitive(deviceId))
                put("since_rev", JsonPrimitive(store.cursor))
                for (e in LocalStore.SYNCED) put(e, JsonArray(batch.filter { it.entity == e }.map(store::pushBody)))
            })
            val res = api.sync(body)
            if ((res.long("protocol") ?: 1L) < 2L) throw ApiError.BadResponse()
            report.pages++
            var hasMore = false
            store.transactional {
                // Conflicts the server won: its copy (in the delta) replaces exactly the pushed version.
                val serverWon = mutableMapOf<Pair<String, String>, Long>()
                (res["conflicts"] as? JsonArray)?.forEach { c ->
                    val o = c as? JsonObject ?: return@forEach
                    report.conflicts++
                    if (o.str("winner") == "server") {
                        val k = (o.str("entity") ?: "") to (o.str("id") ?: "")
                        pushedVersions[k]?.let { serverWon[k] = it }
                    }
                }
                // 1. Acknowledgements (not for server-won rows: acknowledging would mark the losing copy as synced).
                val acks = res["acks"] as? JsonObject ?: JsonObject(emptyMap())
                for ((key, version) in pushedVersions) {
                    if (key in serverWon) continue
                    val rev = (acks[key.first] as? JsonObject)?.long(key.second) ?: continue
                    store.ack(key.first, key.second, rev, version)
                    report.pushed++
                }
                // 2. Rejected rows are parked until edited again (no endless retry).
                (res["rejected"] as? JsonArray)?.forEach { r ->
                    val o = r as? JsonObject ?: return@forEach
                    val e = o.str("entity") ?: return@forEach
                    val id = o.str("id") ?: return@forEach
                    pushedVersions[e to id]?.let { store.reject(e, id, o.str("error") ?: "rejected", it) }
                    report.rejected++
                }
                // 3. Delta.
                val delta = res["delta"] as? JsonObject ?: JsonObject(emptyMap())
                for (e in PULLED) {
                    (delta[e] as? JsonArray)?.forEach { row ->
                        val o = row as? JsonObject ?: return@forEach
                        if (store.applyRemote(e, o, serverWon[e to (o.str("id") ?: "")])) report.received++
                    }
                }
                // 4. Cursor last.
                res.long("server_rev")?.let { store.cursor = it; report.serverRev = it }
                hasMore = res["has_more"]?.let { (it as? JsonPrimitive)?.content == "true" } == true
            }
            if (hasMore) continue // more server changes: pull the next page (pending rows, if any, ride along)
            // Done unless the outbox held more than one batch. Edits made while this request was in flight
            // are pushed by the sync scheduled for them, so this loop can never spin on the same rows.
            if (batch.size < PUSH_BATCH) return report
        }
        return report
    }
}

/** Runs [block] in one durable transaction (exposed for the sync engine). */
fun <T> LocalStore.transactional(block: () -> T): T = daoTransaction(block)
