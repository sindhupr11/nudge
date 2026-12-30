package dev.nudge.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random

class BackupTest {
    private val day = LocalDate.of(2026, 12, 30); private val six = LocalTime.of(18, 0)
    private val full = Contents(listOf(
        Entry(1, Type.ACTIVITY, "Run 5 km", "Slowly\n\"at first\"", Status.ARCHIVED, day, Repeat(Kind.GAP, six, every = 3, date = day)), Entry(2, Type.ROUTINE, "Skincare", added = day, repeat = Repeat(Kind.DAYS, six, setOf(DayOfWeek.MONDAY))),
        Entry(5, Type.ROUTINE, "Drink water", added = day, repeat = Repeat(Kind.HOURS, LocalTime.of(9, 0), every = 2, end = six)), Entry(9, Type.ACTIVITY, "Water the plants 🌱", status = Status.ARCHIVED, added = day, repeat = Repeat(Kind.ONCE, six, date = day))),
        listOf(Tick(2, day), Tick(5, day)), listOf(Limit(INSTAGRAM, "Instagram", 30), Limit("x.y", "Other", 5, false)))
    private fun refuses(text: String, says: String = "damaged") = assertTrue(assertThrows(BadBackup::class.java) { Backup.read(text) }.message!!.contains(says))
    private fun changed(change: JSONObject.() -> Unit) = JSONObject(Backup.write(full)).apply(change).toString()

    @Test fun comesBackTheSame() { assertEquals(full, Backup.read(Backup.write(full))); Contents(emptyList()).let { assertEquals(it, Backup.read(Backup.write(it))) } }
    @Test fun refusesAnythingWrong() {
        refuses("", "isn't a Nudge backup"); refuses("{}", "isn't a Nudge backup"); refuses(Backup.write(full).dropLast(40), "isn't a Nudge backup"); refuses(changed { put("version", 4) }, "newer version")
        refuses(changed { remove("ticks") }); refuses(changed { getJSONArray("entries").getJSONObject(0).put("type", "WISH") }); refuses(changed { getJSONArray("entries").getJSONObject(0).put("id", 2) }); refuses(changed { getJSONArray("entries").getJSONObject(0).put("text", " ") })
        refuses(changed { getJSONArray("ticks").getJSONObject(0).put("entry", 77) }); refuses(changed { getJSONArray("ticks").getJSONObject(0).put("day", "yesterday") }); refuses(changed { getJSONArray("limits").getJSONObject(0).put("minutes", -1) }); refuses(changed { getJSONArray("limits").getJSONObject(1).put("app", INSTAGRAM) })
        refuses(changed { getJSONArray("entries").getJSONObject(2).getJSONObject("remind").put("end", "08:00") })
    }
    @Test fun readsOlderVersions() {
        fun old(version: Int, vararg types: String) = Backup.read("""{"format":"terminal-backup","version":$version,"ticks":[],"limits":[],"entries":[${types.withIndex().joinToString { (i, t) -> """{"id":${i + 1},"type":"$t","text":"a","suggest":false,"status":"${if (i == 0) "ACHIEVED" else "ACTIVE"}","added":"2026-12-30"}""" }}]}""").entries
        assertEquals(listOf(Type.ACTIVITY, Type.ACTIVITY, Type.ROUTINE, Type.ROUTINE), old(1, "GOAL", "IDEA", "HABIT", "ROUTINE").map { it.type }); assertEquals(listOf(Status.ARCHIVED, Status.ACTIVE), old(2, "GOAL", "ACTIVITY").map { it.status }); assertThrows(BadBackup::class.java) { old(3, "GOAL") }
    }
    @Test fun suggestsTwoOfEach() {
        fun e(id: Long, type: Type = Type.ACTIVITY, repeat: Repeat? = null, status: Status = Status.ACTIVE) = Entry(id, type, "$id", status = status, added = day, repeat = repeat)
        val daily = Repeat(Kind.DAYS, six); val r = Type.ROUTINE
        val c = Contents(listOf(e(1), e(2), e(3), e(4, status = Status.ARCHIVED), e(11, r, daily), e(12, r, daily), e(13, r, Repeat(Kind.ONCE, six, date = day)), e(14, r), e(15, r, Repeat(Kind.DAYS, six, setOf(DayOfWeek.MONDAY))), e(16, r, daily), e(17, r, daily, Status.ARCHIVED)), listOf(Tick(16, day), Tick(11, day.minusDays(1))))
        fun ever(on: LocalDate, of: (Suggestions) -> List<Entry>) = (0..99).flatMap { of(suggestions(c, on, Random(it))).also { l -> assertEquals(2, l.size) } }.map { it.id }.toSet()
        assertEquals(setOf(1L, 2L, 3L), ever(day) { it.activities }); assertEquals("due today and not done", setOf(11L, 12L, 13L), ever(day) { it.routines }); assertEquals("a Monday", setOf(11L, 12L, 15L, 16L), ever(day.plusDays(5)) { it.routines })
        suggestions(Contents(emptyList()), day).run { assertTrue(routines.isEmpty() && activities.isEmpty()) }
    }
}
