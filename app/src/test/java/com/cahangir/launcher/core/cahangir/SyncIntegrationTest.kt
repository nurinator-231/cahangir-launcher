package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Against a REAL CahangirAI backend (run by CahangirAI scripts/integration-test.sh, which passes
 * -Pcahangir.testServer and -Pcahangir.testAdmin). Skipped when no server is given.
 * Uses the production transport, client, sync engine and store logic.
 */
class SyncIntegrationTest {
    private val server = System.getProperty("cahangir.testServer", "")
    private val admin = System.getProperty("cahangir.testAdmin", "")

    private inner class Device(val id: String) {
        var token: String? = null
        val api = CahangirApi(UrlConnectionTransport(), server) { token }
        val store = LocalStore(MemoryDao())
        fun pair(secret: String = admin) { token = api.pair(id, "it-$id", secret).token }
        fun sync() = SyncEngine(store, api, id).run()
    }

    private fun unique(name: String) = "$name-${System.nanoTime().toString(36)}"

    @Test fun launcherProtocolAgainstRealBackend() {
        assumeTrue("set -Pcahangir.testServer to run", server.isNotBlank() && admin.isNotBlank())
        val a = Device(unique("launcher")); a.pair()
        val b = Device(unique("second"))
        // Pairing with a single-use code (the admin token is never typed into the second device).
        val code = UrlConnectionTransport().execute(HttpRequest("POST", "$server/api/auth/pairing-codes", mapOf("X-Admin-Token" to admin), null))
        val codeText = (CahangirJson.parseToJsonElement(code.body) as kotlinx.serialization.json.JsonObject).str("code")!!
        b.pair(codeText)
        val caps = a.api.capabilities()
        assertEquals(1, caps.apiContract); assertTrue(caps.features["reminder_ownership"] == true); assertFalse(caps.features["gmail"] == true)

        // Offline work on A: task + reminder owned by A, then an edit before the first sync.
        a.store.saveLocal("tasks", "tsk_${a.id}", jsonObjectOf("title" to "Offline task", "priority" to "high", "status" to "todo"))
        a.store.saveLocal("reminders", "rem_${a.id}", jsonObjectOf("text" to "Offline reminder", "due" to 4_102_444_800_000L, "notify_devices" to "[\"${a.id}\"]", "kind" to "custom"))
        a.store.saveLocal("tasks", "tsk_${a.id}", jsonObjectOf("title" to "Offline task (edited)"))
        assertEquals(2, a.sync().pushed)
        assertEquals(0, a.store.pendingCount())

        // B receives both, with ownership intact; B does not notify for it.
        b.sync()
        assertEquals("Offline task (edited)", b.store.get("tasks", "tsk_${a.id}")!!.data.str("title"))
        val remOnB = b.store.get("reminders", "rem_${a.id}")!!.data
        assertTrue(ReminderRules.notifiesHere(remOnB, a.id)); assertFalse(ReminderRules.notifiesHere(remOnB, b.id))

        // Duplicate push (response lost): pushing identical content again is a no-op on the server.
        val revBefore = a.store.get("tasks", "tsk_${a.id}")!!.serverRev
        a.store.saveLocal("tasks", "tsk_${a.id}", jsonObjectOf("title" to "Offline task (edited)"))
        a.sync()
        assertEquals(revBefore, a.store.get("tasks", "tsk_${a.id}")!!.serverRev)

        // Simultaneous edits from two devices: newer edit wins everywhere, no device is left diverged.
        a.store.saveLocal("tasks", "tsk_${a.id}", jsonObjectOf("title" to "Edit on A"))
        Thread.sleep(5)
        b.store.saveLocal("tasks", "tsk_${a.id}", jsonObjectOf("title" to "Edit on B (newer)"))
        a.sync()
        val rb = b.sync()
        assertTrue(rb.conflicts >= 1)
        a.sync()
        assertEquals("Edit on B (newer)", a.store.get("tasks", "tsk_${a.id}")!!.data.str("title"))
        assertEquals("Edit on B (newer)", b.store.get("tasks", "tsk_${a.id}")!!.data.str("title"))

        // Delete on A versus an older edit on B: the deletion (newer) wins on both.
        b.store.saveLocal("tasks", "tsk_${a.id}", jsonObjectOf("title" to "Older edit on B"))
        Thread.sleep(5)
        a.store.deleteLocal("tasks", "tsk_${a.id}")
        a.sync(); b.sync(); a.sync()
        assertNull(a.store.get("tasks", "tsk_${a.id}")); assertNull(b.store.get("tasks", "tsk_${a.id}"))

        // An invalid row is rejected and parked, the valid ones still go through (partial failure).
        a.store.saveLocal("tasks", "tsk_bad_${a.id}", jsonObjectOf("title" to "x", "priority" to "super"))
        a.store.saveLocal("tasks", "tsk_ok_${a.id}", jsonObjectOf("title" to "fine"))
        val partial = a.sync()
        assertEquals(1, partial.rejected); assertEquals(1, a.store.parkedCount())
        assertFalse(a.store.get("tasks", "tsk_ok_${a.id}")!!.pending)

        // Token rotation, then unpair: A's reminders are released on the server, B learns about it.
        a.token = a.api.rotateToken()
        assertEquals(a.id, a.api.whoami())
        a.api.unpair()
        try { a.api.whoami(); error("revoked token still works") } catch (e: ApiError) { assertTrue(e.authLost) }
        b.sync()
        assertNull(b.store.get("reminders", "rem_${a.id}")!!.data["notify_devices"]?.takeIf { it !is kotlinx.serialization.json.JsonNull })

        // Large batch: 1200 rows in three pushes.
        repeat(1200) { b.store.saveLocal("tasks", "bulk_${b.id}_$it", jsonObjectOf("title" to "bulk $it")) }
        val big = b.sync()
        assertEquals(1200, big.pushed); assertTrue(big.pages >= 3); assertEquals(0, b.store.pendingCount())
        val c = Device(unique("fresh")); c.pair()
        c.sync()
        assertTrue(c.store.list("tasks").count { it.id.startsWith("bulk_${b.id}_") } == 1200)
        assertTrue((c.store.get("tasks", "bulk_${b.id}_0")!!.data["title"] as kotlinx.serialization.json.JsonPrimitive).content == "bulk 0")
        assertTrue(JsonArray(emptyList()).isEmpty())
    }
}
