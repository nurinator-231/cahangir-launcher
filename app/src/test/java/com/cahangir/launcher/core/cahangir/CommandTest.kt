package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.feature.cahangir.WorkspaceUi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class CommandTest {
    private fun obj(s: String): JsonObject = Json.parseToJsonElement(s).jsonObject

    @Test fun executedOnServerIsSavedOnServer() {
        val r = Command.parse(obj("""{"status":"executed","message":"Saxlandı","saved":"server","entity":"tasks","id":"task_1",
            "preview":{"title":"Layihə","category":"Tapşırıq","date":"Cümə","time":"","duration":"3 saat"}}"""))
        assertEquals(Command.Status.EXECUTED, r.status)
        assertEquals(Command.Saved.SERVER, r.saved)
        assertEquals("Layihə", r.title)
        // Blank preview values are dropped; the order of keys is fixed.
        assertEquals(listOf("date", "duration"), r.preview.map { it.key })
        assertFalse(r.waitsForUser)
    }

    @Test fun onlyExecutedRepliesCountAsSaved() {
        for (status in listOf("needs_clarification", "needs_confirmation", "answered", "cancelled", "rejected", "something_new")) {
            val r = Command.parse(obj("""{"status":"$status","message":"x","saved":"server","session_id":"s1"}"""))
            assertEquals(status, Command.Saved.NONE, r.saved)
        }
        // A server that says executed but not saved:"server" is not trusted as saved either.
        assertEquals(Command.Saved.NONE, Command.parse(obj("""{"status":"executed","message":"x"}""")).saved)
    }

    @Test fun sessionIdIsKeptOnlyWhileWaitingForTheUser() {
        val ask = Command.parse(obj("""{"status":"needs_clarification","message":"Saat neçədə?","session_id":"s1","options":["09:00","10:00"]}"""))
        assertEquals("s1", ask.sessionId)
        assertEquals(listOf("09:00", "10:00"), ask.options)
        assertTrue(ask.waitsForUser)
        assertNull(Command.parse(obj("""{"status":"executed","message":"x","saved":"server","session_id":"s1"}""")).sessionId)
    }

    @Test fun unknownStatusIsRejectedNotExecuted() {
        assertEquals(Command.Status.REJECTED, Command.parse(obj("""{"status":"future_thing","message":"?"}""")).status)
    }

    @Test fun clientActions() {
        val replan = Command.parse(obj("""{"status":"client_action","message":"m","client_action":{"type":"replan","change":{"type":"move_unfinished","to":"tomorrow"}}}"""))
        val a = replan.action as Command.Action.Replan
        assertEquals("move_unfinished", a.change?.str("type"))
        assertEquals(Command.Action.Open("plan"), Command.parse(obj("""{"status":"client_action","message":"m","client_action":{"type":"open","target":"plan"}}""")).action)
        assertNull(Command.parse(obj("""{"status":"client_action","message":"m","client_action":{"type":"rm -rf"}}""")).action)
    }

    @Test fun offlinePreviewNeverClaimsSaved() {
        val result = Proposals.Result(listOf(Proposals.TaskProposal("Essay", null, 60, "medium", "study"), Proposals.TaskProposal("Read", null, null, "low", "study")), emptyList())
        val r = Command.offlinePreview(result, "offline", "nothing")
        assertEquals(Command.Status.OFFLINE_PREVIEW, r.status)
        assertEquals(Command.Saved.NONE, r.saved)
        assertTrue(r.waitsForUser)
        assertEquals("Essay", r.title)
        assertEquals(listOf("Read"), r.preview.map { it.value })

        val empty = Command.offlinePreview(Proposals.Result(emptyList(), listOf("Nə vaxt?")), "offline", "nothing")
        assertEquals(Command.Status.REJECTED, empty.status)
        assertEquals("Nə vaxt?", empty.message)

        val saved = Command.savedOnPhone("Saved on this phone", 2)
        assertEquals(Command.Saved.PHONE, saved.saved)
    }
}

class DayRibbonTest {
    private val zone = ZoneId.of("Asia/Baku")
    private val day = LocalDate.of(2026, 12, 10)
    private fun ms(h: Int, m: Int = 0, d: LocalDate = day) = ZonedDateTime.of(d.atTime(h, m), zone).toInstant().toEpochMilli()
    private fun obj(s: String): JsonObject = Json.parseToJsonElement(s).jsonObject

    @Test fun serverDayKeepsKindsAndClipsToTheDay() {
        val r = DayRibbon.fromServer(obj("""{"date":"2026-12-10","waking":{"start":${ms(7)},"end":${ms(23)}},
            "busy":[{"start":${ms(9)},"end":${ms(12)},"title":"Lesson"}],
            "work":[{"start":${ms(13)},"end":${ms(14, 30)},"title":"Essay"}],
            "free":[{"start":${ms(22)},"end":${ms(2, 0, day.plusDays(1))}}],
            "info":[{"title":"Novruz"}],"free_minutes":300}"""), zone)!!
        assertEquals(7 * 60, r.wakeMin)
        assertEquals(23 * 60, r.sleepMin)
        assertEquals(listOf("busy", "work", "free"), r.spans.map { it.kind })
        assertEquals(24 * 60, r.spans.last().endMin) // past midnight is clipped to the end of the day
        assertEquals(listOf("Novruz"), r.info)
        assertEquals(300, r.freeMinutes)
        assertTrue(r.fromServer)
    }

    @Test fun allDayEventsAreInformationUnlessTheyBlock() {
        val agenda = obj("""{"items":[
            {"type":"event","title":"Birthday party","start":${ms(0)},"end":${ms(0, 0, day.plusDays(1))},"all_day":true},
            {"type":"event","title":"Conference","start":${ms(0)},"end":${ms(0, 0, day.plusDays(1))},"all_day":true,"blocks":true},
            {"type":"event","title":"Meeting","start":${ms(15)},"end":${ms(16)}},
            {"type":"block","title":"Study","start":${ms(10)},"end":${ms(11)}}],
            "free":[{"start":${ms(16)},"end":${ms(18)}}]}""")
        val r = DayRibbon.fromAgenda(agenda, day, zone, 8 * 60, 22 * 60, listOf("Aysel"))
        assertEquals(listOf("Birthday party", "Aysel"), r.info)
        assertEquals(listOf("Conference", "Meeting", "Study"), r.spans.filter { it.kind != "free" }.map { it.title })
        assertEquals(120, r.freeMinutes)
        assertFalse(r.fromServer)
    }

    @Test fun feb29BirthdaysAndYearlyHolidays() {
        val b = obj("""{"person":"Leyla","month":2,"day":29}""")
        assertTrue(DayRibbon.birthdayOn(b, LocalDate.of(2027, 2, 28)))
        assertTrue(DayRibbon.birthdayOn(b, LocalDate.of(2028, 2, 29)))
        assertFalse(DayRibbon.birthdayOn(b, LocalDate.of(2028, 2, 28)))
        assertTrue(DayRibbon.birthdayOn(obj("""{"person":"L","month":2,"day":29,"feb29_rule":"mar1"}"""), LocalDate.of(2027, 3, 1)))

        val novruz = obj("""{"title":"Novruz","start_date":"2026-03-20","end_date":"2026-03-24","yearly":true}""")
        assertTrue(DayRibbon.holidayOn(novruz, LocalDate.of(2027, 3, 22)))
        assertFalse(DayRibbon.holidayOn(novruz, LocalDate.of(2027, 3, 25)))
        val once = obj("""{"title":"Trip","start_date":"2026-12-10"}""")
        assertTrue(DayRibbon.holidayOn(once, day))
        assertFalse(DayRibbon.holidayOn(once, LocalDate.of(2027, 12, 10)))
    }

    @Test fun onlyCompleteLessonsCanBeImported() {
        val vm = com.cahangir.launcher.feature.cahangir.CahangirViewModel
        assertTrue(vm.lessonComplete(obj("""{"weekday":1,"start":"09:00","end":"10:20","title":"Riyaziyyat","confidence":0.6}""")))
        assertFalse(vm.lessonComplete(obj("""{"weekday":1,"start":"09:00","end":"10:20","title":""}""")))
        assertFalse(vm.lessonComplete(obj("""{"weekday":8,"start":"09:00","end":"10:20","title":"X"}""")))
        assertFalse(vm.lessonComplete(obj("""{"weekday":2,"start":"9:00","end":"10:20","title":"X"}""")))
        assertFalse(vm.lessonComplete(obj("""{"weekday":2,"start":"11:00","end":"10:20","title":"X"}""")))
    }

    @Test fun wakingWindowPerWeekday() {
        val w = obj("""{"default":["07:00","23:00"],"6":["10:00","01:00"],"7":null}""")
        assertEquals(7 * 60 to 23 * 60, WorkspaceUi.window(w, 1))
        assertEquals(10 * 60 to 60, WorkspaceUi.window(w, 6))
        assertEquals(0 to 0, WorkspaceUi.window(w, 7)) // day off: no planning
        assertEquals(8 * 60 to 22 * 60, WorkspaceUi.window(obj("{}"), 3))
    }

    @Test fun severalItemsToConfirmAndEdit() {
        val r = Command.parse(obj("""{"status":"needs_confirmation","message":"Belə başa düşdüm","session_id":"s1","intent":"create_batch",
            "items":[{"entity":"tasks","title":"Fizika","date":"2026-12-13","time":null,"minutes":null,"estimate":75,"priority":"high","optional":false,"category":"study","note":"Əsas iş"},
                     {"entity":"tasks","title":"Cahangiri inkişaf etdirmək","date":"2026-12-13","priority":"low","optional":true,"earliest":"2026-12-13"},
                     {"entity":"rm -rf","title":"x"},{"entity":"events","title":""}]}"""))
        assertEquals(Command.Status.CONFIRM, r.status)
        assertEquals("s1", r.sessionId)
        assertEquals(2, r.items.size) // unknown kinds and empty titles are dropped
        val (a, b) = r.items
        assertEquals(75, a.estimate); assertNull(a.minutes); assertEquals("high", a.priority)
        assertTrue(b.optional)
        val sent = b.copy(title = "Cahangir: yeni ekran", minutes = 45, optional = false).toWire()
        assertEquals("Cahangir: yeni ekran", sent.str("title"))
        assertEquals(45L, sent.long("minutes"))
        assertFalse(sent.flag("optional"))
        assertEquals("2026-12-13", sent.str("earliest")) // fields this version does not know go back untouched
    }

    @Test fun meetingNeedsDayAndTime() {
        assertFalse(Command.Item("events", "Həkim", date = "2026-12-14").complete)
        assertTrue(Command.Item("events", "Həkim", date = "2026-12-14", time = "15:00").complete)
        assertTrue(Command.Item("tasks", "Referat").complete)
    }

    @Test fun savedItemsCarryIdsAndReplan() {
        val r = Command.parse(obj("""{"status":"executed","message":"Əlavə etdim","saved":"server","entity":"tasks","id":"t1",
            "items":[{"entity":"tasks","title":"Fizika","id":"t1"},{"entity":"tasks","title":"Referat","id":"t2"}],
            "client_action":{"type":"replan","change":null}}"""))
        assertEquals(listOf("t1", "t2"), r.items.map { it.id })
        assertEquals(Command.Action.Replan(null), r.action)
    }

    @Test fun dayChangeUpkeepReplansNow() {
        val r = Command.parse(obj("""{"status":"answered","message":"m","client_action":{"type":"plan_upkeep","date":"2026-12-13"}}"""))
        assertEquals(Command.Action.Replan(null), r.action)
        val done = Command.parse(obj("""{"status":"executed","message":"m","client_action":{"type":"plan_upkeep","task_id":"t9"}}"""))
        assertEquals(Command.Action.PlanUpkeep("t9"), done.action)
    }

    @Test fun awayNowBlocksTheTime() {
        val r = Command.parse(obj("""{"status":"answered","message":"m","intent":"away_now",
            "client_action":{"type":"replan","change":{"type":"unavailable","start":1,"end":2,"label":"Bərbər"}}}"""))
        val a = r.action as Command.Action.Replan
        assertEquals("unavailable", a.change?.str("type"))
    }
}
