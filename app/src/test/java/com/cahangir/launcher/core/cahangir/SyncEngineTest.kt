package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

/** Protocol handling against scripted server responses (the real backend is covered by SyncIntegrationTest). */
class SyncEngineTest {
    private val dao = MemoryDao()
    private val store = LocalStore(dao)
    private val requests = mutableListOf<JsonObject>()
    private var respond: (JsonObject) -> HttpResponse = { HttpResponse(500, "") }
    private val api = CahangirApi({ req -> requests += CahangirJson.parseToJsonElement(req.body!!) as JsonObject; respond(requests.last()) }, "http://100.64.0.1:8000") { "cg_token" }
    private val engine = SyncEngine(store, api, "s25")

    private fun ok(vararg pairs: Pair<String, Any?>) = HttpResponse(200, jsonObjectOf("success" to true, "protocol" to 2, "has_more" to false, *pairs).toString())

    private fun acksFor(body: JsonObject, startRev: Long): JsonObject {
        var rev = startRev
        return JsonObject(LocalStore.SYNCED.associateWith { e -> JsonObject((body[e] as JsonArray).associate { (it as JsonObject).str("id")!! to kotlinx.serialization.json.JsonPrimitive(rev++) }) })
    }

    @Test fun pushesOutboxAppliesAcksThenDeltaThenCursor() {
        store.saveLocal("tasks", "t1", jsonObjectOf("title" to "Offline"))
        store.saveLocal("reminders", "r1", jsonObjectOf("text" to "Pill", "notify_devices" to "[\"s25\"]"))
        respond = { body ->
            ok("acks" to acksFor(body, 10), "server_rev" to 12, "conflicts" to JsonArray(emptyList()), "rejected" to JsonArray(emptyList()),
                "delta" to jsonObjectOf("tasks" to JsonArray(listOf(jsonObjectOf("id" to "remote", "title" to "From PC", "server_rev" to 12))), "reminders" to JsonArray(emptyList())))
        }
        val report = engine.run()
        assertEquals(2, report.pushed); assertEquals(1, report.received)
        assertEquals(0, store.pendingCount())
        assertEquals(12L, store.cursor)
        assertEquals(0L, requests[0].long("since_rev"))
        assertEquals("s25", requests[0].str("device_id"))
        assertEquals("From PC", store.get("tasks", "remote")!!.data.str("title"))
    }

    @Test fun ackBeforeDeltaNeverRegressesARow() {
        store.saveLocal("tasks", "t1", jsonObjectOf("title" to "new title"))
        respond = { ok("acks" to jsonObjectOf("tasks" to jsonObjectOf("t1" to 20)), "server_rev" to 20,
            "delta" to jsonObjectOf("tasks" to JsonArray(listOf(jsonObjectOf("id" to "t1", "title" to "old copy", "server_rev" to 15))))) }
        engine.run()
        assertEquals("new title", store.get("tasks", "t1")!!.data.str("title"))
        assertEquals(20L, store.get("tasks", "t1")!!.serverRev)
    }

    @Test fun editDuringInFlightRequestStaysPending() {
        store.saveLocal("tasks", "t1", jsonObjectOf("title" to "v1"))
        respond = { body -> store.saveLocal("tasks", "t1", jsonObjectOf("title" to "v2")); ok("acks" to acksFor(body, 30), "server_rev" to 30) }
        engine.run()
        val r = store.get("tasks", "t1")!!
        assertTrue(r.pending); assertEquals("v2", r.data.str("title")); assertEquals(30L, r.serverRev)
        assertEquals("loop does not spin on the in-flight edit", 1, requests.size)
        respond = { body -> ok("acks" to acksFor(body, 31), "server_rev" to 31) }
        engine.run()
        assertEquals(30L, requests[1].let { ((it["tasks"] as JsonArray)[0] as JsonObject).long("base_rev") })
        assertFalse(store.get("tasks", "t1")!!.pending)
    }

    @Test fun networkFailureKeepsEverythingPending() {
        store.saveLocal("tasks", "t1", jsonObjectOf("title" to "x"))
        store.cursor = 5
        val failing = SyncEngine(store, CahangirApi({ throw IOException("offline") }, "http://100.64.0.1") { "t" }, "s25")
        try { failing.run(); fail() } catch (e: ApiError.Network) { assertFalse(e.authLost) }
        assertEquals(1, store.pendingCount()); assertEquals(5L, store.cursor)
    }

    @Test fun revokedOrUnknownTokenIsAuthLost() {
        respond = { HttpResponse(403, """{"detail":"Device access has been revoked."}""") }
        try { engine.run(); fail() } catch (e: ApiError) { assertTrue(e is ApiError.Forbidden && e.authLost) }
        respond = { HttpResponse(401, """{"detail":"Invalid or unknown device token."}""") }
        try { engine.run(); fail() } catch (e: ApiError) { assertTrue(e is ApiError.Unauthorized && e.authLost) }
        respond = { HttpResponse(500, "") }
        try { engine.run(); fail() } catch (e: ApiError) { assertTrue(e is ApiError.Server && !e.authLost) }
    }

    @Test fun crashWhileApplyingResponseRollsBackAndRetryIsIdempotent() {
        store.saveLocal("tasks", "t1", jsonObjectOf("title" to "x"))
        respond = { ok("acks" to jsonObjectOf("tasks" to jsonObjectOf("t1" to 40)), "server_rev" to 41,
            "delta" to jsonObjectOf("tasks" to JsonArray(listOf(jsonObjectOf("id" to "r", "title" to "remote", "server_rev" to 41))))) }
        dao.failNextPut = true
        try { engine.run(); fail() } catch (_: IllegalStateException) { }
        assertTrue(store.get("tasks", "t1")!!.pending); assertEquals(0L, store.cursor)
        // Relaunch: the same row is pushed again; the server answers with the same ack (identical content = no-op).
        engine.run()
        assertFalse(store.get("tasks", "t1")!!.pending); assertEquals(41L, store.cursor)
        assertEquals(((requests[0]["tasks"] as JsonArray)[0]), ((requests[1]["tasks"] as JsonArray)[0]))
    }

    @Test fun pagesUntilHasMoreIsFalseAndPushesInBatches() {
        repeat(SyncEngine.PUSH_BATCH + 20) { store.saveLocal("tasks", "t$it", jsonObjectOf("title" to "n$it")) }
        var page = 0
        respond = { body ->
            page++
            HttpResponse(200, jsonObjectOf("protocol" to 2, "acks" to acksFor(body, page * 1000L), "server_rev" to page * 1000L + 999, "has_more" to (page < 3),
                "delta" to jsonObjectOf("tasks" to JsonArray(emptyList()))).toString())
        }
        val report = engine.run()
        assertEquals(3, report.pages)
        assertEquals(SyncEngine.PUSH_BATCH, (requests[0]["tasks"] as JsonArray).size)
        assertEquals(20, (requests[1]["tasks"] as JsonArray).size)
        assertEquals(0, store.pendingCount())
        assertEquals(3999L, store.cursor)
    }

    @Test fun rejectedItemsAreReportedAndParked() {
        store.saveLocal("tasks", "bad", jsonObjectOf("priority" to "super"))
        respond = { ok("acks" to jsonObjectOf(), "server_rev" to 1, "rejected" to JsonArray(listOf(jsonObjectOf("entity" to "tasks", "id" to "bad", "error" to "priority: invalid")))) }
        assertEquals(1, engine.run().rejected)
        assertEquals(1, store.parkedCount())
        engine.run()
        assertEquals("parked row not re-sent", 0, (requests[1]["tasks"] as JsonArray).size)
    }

    @Test fun serverWonConflictReplacesExactlyThePushedVersion() {
        store.applyRemote("tasks", jsonObjectOf("id" to "c", "title" to "base", "server_rev" to 5))
        store.saveLocal("tasks", "c", jsonObjectOf("title" to "mine"))
        respond = { ok("acks" to jsonObjectOf("tasks" to jsonObjectOf("c" to 8)), "server_rev" to 9,
            "conflicts" to JsonArray(listOf(jsonObjectOf("entity" to "tasks", "id" to "c", "winner" to "server", "reason" to "newer_edit_wins"))),
            "delta" to jsonObjectOf("tasks" to JsonArray(listOf(jsonObjectOf("id" to "c", "title" to "theirs", "server_rev" to 8))))) }
        val report = engine.run()
        assertEquals(1, report.conflicts)
        assertEquals("theirs", store.get("tasks", "c")!!.data.str("title"))
        assertFalse(store.get("tasks", "c")!!.pending)
    }

    @Test fun oldServerProtocolIsRefused() {
        respond = { HttpResponse(200, """{"success":true,"protocol":1}""") }
        try { engine.run(); fail() } catch (_: ApiError.BadResponse) { }
    }
}
