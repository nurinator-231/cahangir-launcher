package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/**
 * The smart-schedule rules (subjectKey, learnedRatioFor, suggestFreeTime) must give the same
 * answers on the phone (Rhino) as in Node and in the backend. The cases are CahangirAI's
 * shared/planner/fixtures/smart.json, copied here by scripts/sync-shared.sh.
 */
class SmartPlannerTest {
    private val originalTz = TimeZone.getDefault()
    @After fun restoreTz() = TimeZone.setDefault(originalTz)

    private val planner = String(java.io.File("src/main/assets/planner/planner.js").readBytes(), Charsets.UTF_8)

    private fun engine() = PlannerEngine { listOf("planner.js" to planner, "harness.js" to Res.text("planner/harness.js")) }

    @Test fun smartFixturesMatchOnRhino() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Baku"))
        val fixture = JsonPrimitive(Res.text("planner/smart.json")).toString() // a JS string literal
        val script = """
            (function () {
              var P = CahangirPlanner, H = CahangirFixtures, F = JSON.parse($fixture), bad = [], n = 0;
              function check(name, got, want) { n++; var g = H.canonical(got), w = H.canonical(want); if (g !== w) bad.push(name + '\n  want ' + w + '\n  got  ' + g); }
              F.subjects.forEach(function (c) { check('subjectKey ' + c.title, P.subjectKey(c.title), c.expected); });
              F.ratio_cases.forEach(function (c) { check('ratio ' + c.category + '/' + c.subject, P.learnedRatioFor(F.ratio_history, c.category, c.subject), c.expected); });
              F.slot_cases.forEach(function (c) {
                var got = P.suggestFreeTime(H.resolve(c.free), H.resolve(c.goals), H.resolve(c.now)).map(function (x) {
                  return { start: x.start, end: x.end, minutes: x.minutes, kind: x.kind, goal_id: x.goal_id, title: x.title };
                });
                check('slots ' + c.name, got, H.resolve(c.expected));
              });
              F.activities.forEach(function (c) { var k = P.activityKind(c.title); check('activity ' + c.title, k ? k.kind : null, c.kind); });
              return n + '|' + bad.join('\n');
            })()
        """.trimIndent()
        val (count, mismatches) = engine().evalString(script).split("|", limit = 2)
        assertTrue("smart cases were lost", count.toInt() >= 30)
        assertEquals("smart rules differ on Rhino:\n$mismatches", "", mismatches)
    }

    @Test fun defaultGoalsFillAnEmptyEvening() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Baku"))
        val out = engine().evalString(
            """
            (function () {
              var d = function (h) { return new Date(2031, 4, 12, h, 0).getTime(); };
              var s = CahangirPlanner.suggestFreeTime([{ start: d(17), end: d(20) }], [], d(8));
              return s.map(function (x) { return x.kind; }).join(',');
            })()
            """.trimIndent()
        )
        assertTrue("no suggestion for a free evening: '$out'", out.isNotEmpty())
    }
}
