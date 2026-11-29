package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalStoreTest {
    private var now = 1_000L
    private val dao = MemoryDao()
    private val store = LocalStore(dao) { now++ }

    @Test fun offlineCreateAndEditAreDurablePendingChanges() {
        store.saveLocal("tasks", "t1", jsonObjectOf("title" to "Offline task", "status" to "todo"))
        val r = store.saveLocal("tasks", "t1", jsonObjectOf("priority" to "high"))
        assertTrue(r.pending)
        assertEquals(2L, r.localVersion)
        assertEquals("Offline task", r.data.str("title"))
        assertEquals("high", r.data.str("priority"))
        assertEquals(JsonNull, store.pushBody(r)["base_rev"]) // never seen by the server
        assertEquals(1, store.pendingCount())
        assertTrue((r.data.long("updated_at") ?: 0) > (r.data.long("created_at") ?: 0))
    }

    @Test fun ackForAnOlderVersionNeverClearsANewerEdit() {
        val v1 = store.saveLocal("tasks", "t1", jsonObjectOf("title" to "A"))
        store.saveLocal("tasks", "t1", jsonObjectOf("title" to "B")) // edited while v1 was in flight
        store.ack("tasks", "t1", 7, v1.localVersion)
        val r = store.get("tasks", "t1")!!
        assertTrue("still pending", r.pending)
        assertEquals("next push is based on rev 7 (fast-forward)", 7L, r.serverRev)
        assertEquals("B", r.data.str("title"))
        store.ack("tasks", "t1", 9, r.localVersion)
        assertFalse(store.get("tasks", "t1")!!.pending)
        assertEquals(9L, store.get("tasks", "t1")!!.data.long("server_rev"))
    }

    @Test fun remoteRowsNeverOverwritePendingEditsSilently() {
        store.saveLocal("reminders", "r1", jsonObjectOf("text" to "local edit"))
        assertFalse(store.applyRemote("reminders", jsonObjectOf("id" to "r1", "text" to "server", "server_rev" to 5)))
        assertEquals("local edit", store.get("reminders", "r1")!!.data.str("text"))
        // The server won a conflict against exactly the pushed version: the server copy replaces it.
        val pushed = store.get("reminders", "r1")!!.localVersion
        assertTrue(store.applyRemote("reminders", jsonObjectOf("id" to "r1", "text" to "server", "server_rev" to 6), serverWonFor = pushed))
        assertEquals("server", store.get("reminders", "r1")!!.data.str("text"))
        assertFalse(store.get("reminders", "r1")!!.pending)
    }

    @Test fun serverWinOnOlderVersionKeepsNewerLocalEdit() {
        val v1 = store.saveLocal("tasks", "t1", jsonObjectOf("title" to "pushed"))
        store.saveLocal("tasks", "t1", jsonObjectOf("title" to "newer, not pushed yet"))
        assertFalse(store.applyRemote("tasks", jsonObjectOf("id" to "t1", "title" to "server", "server_rev" to 11), serverWonFor = v1.localVersion))
        val r = store.get("tasks", "t1")!!
        assertEquals("newer, not pushed yet", r.data.str("title"))
        assertEquals(11L, r.serverRev)
    }

    @Test fun staleRemoteCopyIsIgnoredAndUnknownColumnsAreKept() {
        store.applyRemote("tasks", jsonObjectOf("id" to "t2", "title" to "v9", "server_rev" to 9, "future_column" to "keep me"))
        assertFalse(store.applyRemote("tasks", jsonObjectOf("id" to "t2", "title" to "v4", "server_rev" to 4)))
        assertEquals("v9", store.get("tasks", "t2")!!.data.str("title"))
        val edited = store.saveLocal("tasks", "t2", jsonObjectOf("status" to "done"))
        assertEquals("keep me", store.pushBody(edited).str("future_column"))
        assertEquals(9L, store.pushBody(edited).long("base_rev"))
        assertNull("local bookkeeping is not sent", store.pushBody(edited)["server_rev"])
    }

    @Test fun tombstonesPropagateAndAreRemovedOnlyAfterAck() {
        store.applyRemote("tasks", jsonObjectOf("id" to "t3", "title" to "x", "server_rev" to 3))
        val del = store.deleteLocal("tasks", "t3")!!
        assertTrue(del.pending && del.data.flag("deleted"))
        assertTrue(store.list("tasks").isEmpty())
        assertEquals(1, store.outbox(10).size)
        store.ack("tasks", "t3", 4, del.localVersion)
        assertNull(store.get("tasks", "t3"))
        store.applyRemote("tasks", jsonObjectOf("id" to "t4", "title" to "y", "server_rev" to 5))
        assertTrue(store.applyRemote("tasks", jsonObjectOf("id" to "t4", "deleted" to 1, "server_rev" to 6)))
        assertNull(store.get("tasks", "t4"))
    }

    @Test fun rejectedRowsAreParkedUntilEdited() {
        val r = store.saveLocal("tasks", "bad", jsonObjectOf("priority" to "super"))
        store.reject("tasks", "bad", "priority: must be one of low, medium, high, urgent", r.localVersion)
        assertTrue(store.outbox(10).isEmpty())
        assertEquals(1, store.parkedCount())
        store.saveLocal("tasks", "bad", jsonObjectOf("priority" to "high"))
        assertEquals(1, store.outbox(10).size)
    }

    @Test fun failedTransactionLeavesNothingHalfWritten() {
        store.saveLocal("tasks", "t5", jsonObjectOf("title" to "safe"))
        store.cursor = 10
        dao.failNextPut = true
        try {
            store.transactional { store.cursor = 99; store.saveLocal("tasks", "t5", jsonObjectOf("title" to "lost?")) }
        } catch (_: IllegalStateException) { }
        assertEquals(10L, store.cursor)
        assertEquals("safe", store.get("tasks", "t5")!!.data.str("title"))
    }

    @Test fun memoriesAreReadOnlyOnThisDevice() {
        try {
            store.saveLocal("memories", "m1", jsonObjectOf("fact_text" to "x")); error("should fail")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun syncingNewEntityTypesRepullsOnceWithoutLosingPendingEdits() {
        // A store written by a version that synced only tasks and reminders.
        dao.setMeta(LocalStore.ENTITY_SET, "tasks,reminders,memories")
        store.cursor = 500
        store.saveLocal("tasks", "t1", jsonObjectOf("title" to "Offline edit"))
        assertTrue(store.ensureEntitySet())
        assertEquals(0L, store.cursor)
        assertTrue(store.get("tasks", "t1")!!.pending)
        store.cursor = 700
        assertFalse("only once", store.ensureEntitySet())
        assertEquals(700L, store.cursor)
        // Events and planned sessions are now ordinary synced, locally editable entities.
        assertTrue(store.saveLocal("events", "evt_1", jsonObjectOf("title" to "Lecture")).pending)
        assertTrue(store.saveLocal("plan_blocks", "blk_1", jsonObjectOf("task_id" to "t1")).pending)
    }
}
