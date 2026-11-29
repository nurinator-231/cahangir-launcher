package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderRulesTest {
    private fun local(text: String, zone: ZoneId) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private fun resolve(e: JsonElement, zone: ZoneId): JsonElement =
        if (e is JsonObject && e.containsKey("\$local")) JsonPrimitive(local(e.str("\$local")!!, zone)) else e

    /** Kotlin recurrence == planner.js nextDue for every shared nextDue fixture (DST, intervals, bad input). */
    @Test fun nextDueMatchesPlannerFixtures() {
        val cases = ((CahangirJson.parseToJsonElement(Res.text("planner/cases.json")) as JsonObject)["cases"] as JsonArray).map { it as JsonObject }
        val results = (CahangirJson.parseToJsonElement(Res.text("planner/expected.json")) as JsonObject)["results"] as JsonObject
        val nextDue = cases.filter { it.str("call") == "nextDue" }
        assertTrue(nextDue.size >= 8)
        for (c in nextDue) {
            val zone = ZoneId.of(c.str("tz"))
            val args = (c["args"] as JsonArray).map { resolve(it, zone) }
            val repeat = when (val r = args[1]) {
                is JsonObject -> r
                is JsonPrimitive -> if (r is JsonNull) null else CahangirJson.parseToJsonElement(r.content) as JsonObject
                else -> null
            }
            val got = ReminderRules.nextDue((args[0] as JsonPrimitive).content.toLong(), repeat, (args[2] as JsonPrimitive).content.toLong(), zone)
            val want = (results[c.str("name")] as JsonPrimitive).content
            assertEquals(c.str("name"), want, got?.toString() ?: "null")
        }
    }

    private fun rem(id: String, due: Long?, owners: List<String>? = null, vararg extra: Pair<String, Any?>) =
        jsonObjectOf("id" to id, "text" to id, "due" to due, "done" to 0, "deleted" to 0, "notify_devices" to owners?.let { CahangirJson.encodeToString(JsonArray.serializer(), JsonArray(it.map(::JsonPrimitive))) }, *extra)

    @Test fun launcherNotifiesOnlyForExplicitOwnership() {
        assertFalse("unassigned stays with legacy devices", ReminderRules.notifiesHere(rem("a", 1), "s25"))
        assertTrue("unassigned alerts here once the old app is gone", ReminderRules.notifiesHere(rem("a", 1), "s25", adoptUnassigned = true))
        assertFalse("assigned elsewhere is never adopted", ReminderRules.notifiesHere(rem("c", 1, listOf("pc")), "s25", adoptUnassigned = true))
        assertTrue(ReminderRules.notifiesHere(rem("b", 1, listOf("s25")), "s25"))
        assertFalse(ReminderRules.notifiesHere(rem("c", 1, listOf("pc")), "s25"))
        assertTrue(ReminderRules.notifiesHere(rem("d", 1).with("notify_devices" to JsonArray(listOf(JsonPrimitive("s25")))), "s25"))
        assertFalse(ReminderRules.notifiesHere(rem("e", 1).with("notify_devices" to "garbage"), "s25"))
        assertEquals(listOf("pc", "s25"), ReminderRules.withOwner(rem("f", 1, listOf("pc")), "s25", true))
        assertNull("last owner removed -> unassigned, never an empty list", ReminderRules.withOwner(rem("g", 1, listOf("s25")), "s25", false))
    }

    @Test fun nextTriggerOnlyForOwnedActiveUnfired() {
        val now = 1_000_000L
        val rows = listOf(
            ReminderRules.Candidate(rem("owned_late", now + 50_000, listOf("me")), null),
            ReminderRules.Candidate(rem("owned_soon", now + 10_000, listOf("me")), null),
            ReminderRules.Candidate(rem("other", now + 1_000, listOf("pc")), null),
            ReminderRules.Candidate(rem("unassigned", now + 2_000), null),
            ReminderRules.Candidate(rem("done", now + 3_000, listOf("me"), "done" to 1), null),
            ReminderRules.Candidate(rem("fired", now - 5_000, listOf("me")), now - 4_000),
        )
        assertEquals(now + 10_000, ReminderRules.nextTrigger(rows, "me", now))
        // Overdue and not fired yet: fire immediately (missed while the phone was off).
        assertEquals(now, ReminderRules.nextTrigger(rows + ReminderRules.Candidate(rem("missed", now - 60_000, listOf("me")), null), "me", now))
        assertNull(ReminderRules.nextTrigger(rows, "nobody", now))
        assertEquals(now + 1_000, ReminderRules.nextTrigger(listOf(ReminderRules.Candidate(rem("u", now + 1_000), null)), "me", now, adoptUnassigned = true))
        assertNull(ReminderRules.nextTrigger(listOf(ReminderRules.Candidate(rem("u", now + 1_000), null)), "me", now))
        // Snooze moves the effective time.
        assertEquals(now + 7_000, ReminderRules.nextTrigger(listOf(ReminderRules.Candidate(rem("s", now - 1, listOf("me"), "snooze" to now + 7_000), now - 1)), "me", now))
    }

    @Test fun decideMissedStaleAndRecurring() {
        val baku = ZoneId.of("Asia/Baku")
        val now = local("2026-11-14T09:00", baku)
        assertFalse(ReminderRules.decide(rem("x", now - 60_000), now, baku).missed)
        assertTrue(ReminderRules.decide(rem("y", now - 3_600_000), now, baku).missed)
        assertFalse("older than a day: not shown", ReminderRules.decide(rem("z", now - 3 * 86_400_000L), now, baku).notify)
        val rec = ReminderRules.decide(rem("r", local("2026-11-14T08:00", baku), null, "repeat" to "{\"type\":\"daily\"}"), now, baku)
        assertEquals(local("2026-11-15T08:00", baku), rec.nextDue)
        assertTrue(ReminderRules.isDue(rem("d", now - 1), null, now))
        assertFalse(ReminderRules.isDue(rem("d", now - 1), now, now))
    }
}
