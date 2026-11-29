package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/**
 * The planner on this device must behave exactly like the authoritative planner.js under Node.
 * Inputs (cases.json) and Node's outputs (expected.json) come from CahangirAI
 * (shared/planner/fixtures, copied by scripts/sync-shared.sh); this test runs every case through
 * the launcher's own [PlannerEngine] on Rhino and compares the canonical JSON byte for byte.
 */
class PlannerEquivalenceTest {
    private val originalTz = TimeZone.getDefault()
    @After fun restoreTz() = TimeZone.setDefault(originalTz)

    /** The exact file shipped in the APK (unit tests run in the module directory). */
    private val planner = java.io.File("src/main/assets/planner/planner.js").readBytes()
    private val expected = CahangirJson.parseToJsonElement(Res.text("planner/expected.json")) as JsonObject

    @Test fun shippedPlannerIsTheOneTheFixturesWereGeneratedFrom() {
        assertEquals("fixtures are stale: run CahangirAI scripts/sync-shared.sh <launcher>", expected.str("planner_sha256"), Res.sha256(planner))
        assertEquals(expected.str("harness_sha256"), Res.sha256(Res.bytes("planner/harness.js")))
        assertEquals(expected.str("cases_sha256"), Res.sha256(Res.bytes("planner/cases.json")))
    }

    @Test fun everySharedFixtureMatchesNode() {
        val cases = (CahangirJson.parseToJsonElement(Res.text("planner/cases.json")) as JsonObject)["cases"] as JsonArray
        val results = expected["results"] as JsonObject
        val engine = PlannerEngine { listOf("planner.js" to String(planner, Charsets.UTF_8), "harness.js" to Res.text("planner/harness.js")) }
        val mismatches = mutableListOf<String>()
        for (c in cases) {
            c as JsonObject
            TimeZone.setDefault(TimeZone.getTimeZone(c.str("tz")))
            val caseJson = JsonPrimitive(c.toString()).toString() // a JS string literal
            val got = engine.evalString("CahangirFixtures.run($caseJson)")
            val want = (results[c.str("name")] as JsonPrimitive).content
            if (got != want) mismatches += "${c.str("name")}\n  want $want\n  got  $got"
        }
        assertTrue("${mismatches.size} of ${cases.size} differ:\n" + mismatches.joinToString("\n"), mismatches.isEmpty())
        assertEquals("every case has a Node result", results.size, cases.size)
        assertTrue("fixtures were lost", cases.size >= 40)
    }

    @Test fun engineIsLazyAndReleasable() {
        var loads = 0
        val engine = PlannerEngine { loads++; listOf("planner.js" to String(planner, Charsets.UTF_8)) }
        assertEquals(0, loads)
        val out = engine.callJson("parse", "Clean the garage", 1_794_632_400_000.0)
        assertTrue(out.contains("\"title\":\"Clean the garage\""))
        engine.callJson("parse", "Buy milk", 1_794_632_400_000.0)
        assertEquals("compiled once, reused", 1, loads)
        engine.release()
        assertEquals(false, engine.isLoaded)
        engine.callJson("parse", "Buy milk", 1_794_632_400_000.0)
        assertEquals(2, loads)
    }
}
