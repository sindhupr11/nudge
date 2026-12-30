package dev.nudge.app

import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ScheduleTest {
    private fun at(s: String) = LocalDateTime.parse(s)
    private val six = LocalTime.of(18, 0)
    private fun Repeat.next(n: Int, from: String) = generateSequence(after(at(from))) { after(it) }.take(n).map { "$it" }.toList()

    @Test fun once() { val r = Repeat(Kind.ONCE, six, date = LocalDate.of(2026, 12, 30)); assertEquals(listOf("2026-12-30T18:00"), r.next(3, "2026-12-29T20:00")); assertNull(r.after(at("2026-12-30T18:00"))) }
    @Test fun everyDayAcrossAYear() = assertEquals(listOf("2026-12-31T18:00", "2027-01-01T18:00"), Repeat(Kind.DAYS, six).next(2, "2026-12-30T18:00"))
    @Test fun chosenDays() { // 30 December 2026 is a Wednesday
        assertEquals(listOf("2026-12-30T18:00", "2027-01-04T18:00", "2027-01-06T18:00"), Repeat(Kind.DAYS, six, setOf(MONDAY, WEDNESDAY)).next(3, "2026-12-30T17:59"))
        assertEquals("2027-01-06T18:00", "${Repeat(Kind.DAYS, six, setOf(WEDNESDAY)).after(at("2026-12-30T18:00"))}")
    }
    @Test fun everyFewDays() {
        val r = Repeat(Kind.GAP, six, every = 3, date = LocalDate.of(2027, 2, 26)); assertEquals(listOf("2027-02-26T18:00", "2027-03-01T18:00", "2027-03-04T18:00"), r.next(3, "2026-12-30T12:00"))
        assertEquals("2027-03-04T18:00", "${r.after(at("2027-03-01T18:00"))}"); assertEquals("2028-02-26T18:00", "${r.copy(every = 365).after(at("2027-02-26T18:00"))}")
    }
    @Test fun everyFewHours() {
        val r = Repeat(Kind.HOURS, LocalTime.of(9, 30), every = 4, end = LocalTime.of(18, 0)); assertEquals(listOf("2026-12-31T09:30", "2026-12-31T13:30", "2026-12-31T17:30", "2027-01-01T09:30"), r.next(4, "2026-12-30T18:00"))
        assertEquals(listOf("2026-12-30T23:00", "2026-12-31T22:00"), Repeat(Kind.HOURS, LocalTime.of(22, 0), every = 1, end = LocalTime.of(23, 30)).next(2, "2026-12-30T22:00")) // never past midnight
    }
    @Test fun refusesWhatMakesNoSense() {
        fun bad(make: () -> Repeat) = assertThrows(IllegalArgumentException::class.java) { make() }
        bad { Repeat(Kind.ONCE, six) }; bad { Repeat(Kind.DAYS, six, emptySet()) }; bad { Repeat(Kind.GAP, six, every = 0, date = LocalDate.MIN) }; bad { Repeat(Kind.HOURS, six, every = 2, end = six) }; bad { Repeat(Kind.HOURS, six, every = 2) }
    }
    @Test fun labels() {
        assertEquals("Every day at 18:00", Repeat(Kind.DAYS, six).label()); assertEquals("Mon, Fri at 18:00", Repeat(Kind.DAYS, six, setOf(FRIDAY, MONDAY)).label()); assertEquals("Every 3 days at 18:00", Repeat(Kind.GAP, six, every = 3, date = LocalDate.MIN).label())
        assertEquals("Every 2 hours, 09:00 to 18:00", Repeat(Kind.HOURS, LocalTime.of(9, 0), every = 2, end = six).label()); assertEquals("2026-12-30 at 18:00", Repeat(Kind.ONCE, six, date = LocalDate.of(2026, 12, 30)).label())
        assertEquals(setOf(MONDAY, SUNDAY), setOf(MONDAY, SUNDAY).bits.toDays())
    }
    @Test fun showsOnceAndCatchesUp() {
        val r = Repeat(Kind.DAYS, six); val due = at("2026-12-30T18:00"); val tomorrow = at("2026-12-31T18:00")
        assertEquals(Plan(false, due), plan(null, r, at("2026-12-30T10:00"))); assertEquals(Plan(false, due), plan(due, r, at("2026-12-30T17:59"))); assertEquals(Plan(true, tomorrow), plan(due, r, due)); assertEquals(Plan(false, tomorrow), plan(tomorrow, r, due))
        assertEquals("late, the same day", Plan(true, tomorrow), plan(due, r, at("2026-12-30T23:00"))); assertEquals("too late", Plan(false, at("2027-01-02T18:00")), plan(due, r, at("2027-01-02T08:00")))
        assertEquals("clock moved back", Plan(false, at("2026-12-20T18:00")), plan(due, r, at("2026-12-20T08:00")))
        val hours = Repeat(Kind.HOURS, LocalTime.of(9, 0), every = 1, end = six); assertEquals("one, not eight", Plan(true, at("2026-12-30T18:00")), plan(at("2026-12-30T09:00"), hours, at("2026-12-30T17:30")))
        val once = Repeat(Kind.ONCE, six, date = LocalDate.of(2026, 12, 30)); assertEquals("still worth showing", Plan(true, null), plan(due, once, at("2027-01-02T08:00")))
    }
}
