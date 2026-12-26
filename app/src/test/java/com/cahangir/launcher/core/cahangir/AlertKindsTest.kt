package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.core.cahangir.ItemAlerts.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

class AlertKindsTest {
    private fun event(title: String, place: String = "") = AlertKinds.of(Kind.EVENT, title, place)

    @Test fun onlyWakingUpAndGoingToBedAreThose() {
        listOf("Oyanmaq", "Yuxudan durmaq", "Səhər oyanmaq", "YUXUDAN OYANMAQ", "Wake up").forEach { assertEquals(it, Kind.WAKE, event(it)) }
        listOf("Yatmaq", "Yatmaq vaxtı", "Yatmağa getmək", "Bedtime").forEach { assertEquals(it, Kind.SLEEP, event(it)) }
        // The word is in there, but the item is something else.
        assertEquals(Kind.EVENT, event("Yatmazdan əvvəl kitab oxumaq"))
        assertEquals(Kind.EVENT, event("Oyanış filmi"))
        assertEquals(Kind.EVENT, event("Get"))
    }

    @Test fun mealsAreMealsOnlyAlone() {
        listOf("Nahar", "Şam yeməyi", "Nahar fasiləsi", "Fasilə", "İstirahət").forEach { assertEquals(it, Kind.MEAL, event(it)) }
        assertEquals(Kind.EVENT, event("Nigarla nahar"))
    }

    @Test fun somewhereToBeIsAPlaceOrGoing() {
        assertEquals(Kind.GO, event("Həkim", "Nərimanov"))
        assertEquals(Kind.GO, event("Universitetə getmək"))
        assertEquals(Kind.EVENT, event("Onlayn görüş"))
        // A reminder and a task's own moment are at their exact minute, so they never become "ahead of time".
        assertEquals(Kind.REMINDER, AlertKinds.of(Kind.REMINDER, "Bazara getmək"))
        assertEquals(Kind.REMIND, AlertKinds.of(Kind.REMIND, "Bazara getmək"))
        assertEquals(Kind.WAKE, AlertKinds.of(Kind.REMINDER, "Oyanmaq"))
        assertEquals(Kind.LESSON, AlertKinds.of(Kind.LESSON, "Yatmaq", "2-504"))
    }

    @Test fun whatIsSaid() {
        assertEquals("Riyazi analiz dərsi başlayır, otaq 2-504", SpokenAlert.sentence(Kind.LESSON, "Riyazi analiz", "2-504", 0))
        assertEquals("30 dəqiqə sonra Həkim, yer: Nərimanov", SpokenAlert.sentence(Kind.GO, "Həkim", "Nərimanov", 30))
        assertEquals("1 saat 15 dəqiqə", SpokenAlert.span(75))
        assertEquals("Hesabat üçün vaxt çatdı", SpokenAlert.sentence(Kind.DEADLINE, "Hesabat", "", 0))
        assertEquals("Xatırladıram: Dərmanı götür", SpokenAlert.sentence(Kind.REMINDER, "Dərmanı götür", "", 0))
        assertEquals("Bu gün üçün tapşırıq: A", SpokenAlert.dayTasks(listOf("A")))
        assertEquals("Bu gün üçün 4 tapşırıq var: A, B, C və daha 1", SpokenAlert.dayTasks(listOf("A", "B", "C", "D")))
    }
}
