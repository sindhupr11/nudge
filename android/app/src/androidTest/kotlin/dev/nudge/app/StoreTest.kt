package dev.nudge.app

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class StoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var store: Store
    private val day = LocalDate.of(2026, 12, 30); private val six = LocalTime.of(18, 0); private val daily = Repeat(Kind.DAYS, six)
    private fun at(s: String) = LocalDateTime.parse(s)
    private fun e(text: String, type: Type = Type.ACTIVITY, repeat: Repeat? = null) = Entry(0, type, text, added = day, repeat = repeat)
    private fun Due.texts() = show.map { it.text }

    @Before fun start() { context.deleteDatabase("t.db"); store = Store(context, "t.db") }
    @After fun end() { store.close(); context.deleteDatabase("t.db") }

    @Test fun startsWithInstagram() = assertEquals(Contents(emptyList(), emptyList(), listOf(Limit(INSTAGRAM, "Instagram", 30))), store.all())
    @Test fun updatesFromTheFirstVersion() {
        store.close(); context.deleteDatabase("t.db")
        context.openOrCreateDatabase("t.db", 0, null).use { db ->
            db.execSQL("CREATE TABLE entries (id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL, text TEXT NOT NULL, note TEXT, suggest INTEGER NOT NULL, status TEXT NOT NULL, added TEXT NOT NULL, kind TEXT, time TEXT, days INTEGER, every INTEGER, date TEXT, end_time TEXT, next TEXT)")
            db.execSQL("CREATE TABLE ticks (entry_id INTEGER NOT NULL REFERENCES entries(id) ON DELETE CASCADE, day TEXT NOT NULL, PRIMARY KEY (entry_id, day))"); db.execSQL("CREATE TABLE limits (app TEXT PRIMARY KEY, name TEXT NOT NULL, minutes INTEGER NOT NULL, is_on INTEGER NOT NULL)")
            db.execSQL("INSERT INTO entries (type, text, suggest, status, added, kind, time, days, every) VALUES ('IDEA', 'a', 0, 'ACTIVE', '2026-12-30', 'DAYS', '18:00', 127, 1), ('HABIT', 'b', 1, 'ACHIEVED', '2026-12-30', NULL, NULL, NULL, NULL)"); db.execSQL("INSERT INTO ticks VALUES (2, '2026-12-30')"); db.execSQL("INSERT INTO limits VALUES ('x', 'X', 45, 0)"); db.version = 1
        }
        store = Store(context, "t.db"); assertEquals(Contents(listOf(Entry(1, Type.ACTIVITY, "a", added = day, repeat = daily), Entry(2, Type.ROUTINE, "b", status = Status.ARCHIVED, added = day)), listOf(Tick(2, day)), listOf(Limit("x", "X", 45, false))), store.all())
    }
    @Test fun keepsEveryKind() {
        val all = listOf(e(" Skincare ", Type.ROUTINE, Repeat(Kind.DAYS, six, setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY))), e("a", repeat = Repeat(Kind.GAP, six, every = 3, date = day)), e("b", repeat = Repeat(Kind.HOURS, six, every = 2, end = LocalTime.of(22, 5))), e("c", repeat = Repeat(Kind.ONCE, six, date = day)), e("d").copy(note = "x\ny", status = Status.ARCHIVED))
        val ids = all.map(store::put); assertEquals(all.zip(ids) { x, id -> x.copy(id = id, text = x.text.trim()) }, store.all().entries)
    }
    @Test fun changingAndUndoing() {
        val id = store.put(e("Read", Type.ROUTINE)); store.tick(id, day, true); store.tick(id, day, true); store.put(store.all().entries[0].copy(text = "Read more")); store.mark(id, Status.ARCHIVED); val before = store.all(); assertEquals(1, before.ticks.size)
        val undo = store.delete(id); assertTrue(store.all().run { entries.isEmpty() && ticks.isEmpty() }); store.tick(id, day, true); assertTrue("a leftover notification", store.all().ticks.isEmpty()); undo(); assertEquals(before, store.all()); store.tick(id, day, false); assertTrue(store.all().ticks.isEmpty())
        val back = store.deleteLimit(before.limits[0]); assertTrue(store.limits().isEmpty()); back(); assertEquals(before.limits, store.limits())
    }
    @Test fun remindsOnTime() {
        store.put(e("a", repeat = daily)); store.put(e("b", Type.ROUTINE, daily)); store.put(e("off")); assertEquals(Due(emptyList(), at("2026-12-30T18:00")), store.due(at("2026-12-30T12:00")))
        assertEquals("both in the same minute", listOf("a", "b"), store.due(at("2026-12-30T18:00:01")).texts()); assertEquals(Due(emptyList(), at("2026-12-31T18:00")), store.due(at("2026-12-30T18:00:02")))
    }
    @Test fun staysQuiet() {
        val a = store.put(e("ticked", Type.ROUTINE, daily)); val b = store.put(e("archived", repeat = daily)); store.due(at("2026-12-30T12:00")); store.tick(a, day, true); store.mark(b, Status.ARCHIVED)
        assertEquals(emptyList<String>(), store.due(at("2026-12-30T18:00")).texts()); store.mark(b, Status.ACTIVE); assertEquals("not for the time it was away", emptyList<String>(), store.due(at("2026-12-31T17:00")).texts()); assertEquals(listOf("ticked", "archived"), store.due(at("2026-12-31T18:00")).texts())
    }
    @Test fun aNewTimeStartsFresh() { val id = store.put(e("a", repeat = daily)); store.due(at("2026-12-30T12:00")); store.put(store.all().entries[0].copy(repeat = daily.copy(time = LocalTime.of(9, 0)))); assertEquals(Due(emptyList(), at("2026-12-31T09:00")), store.due(at("2026-12-30T18:30"))); store.put(store.all().entries.first { it.id == id }.copy(text = "b")); assertEquals("only the words changed", listOf("b"), store.due(at("2026-12-31T09:00")).texts()) }
    @Test fun onceThenOff() { store.put(e("a", repeat = Repeat(Kind.ONCE, six, date = day))); store.due(at("2026-12-30T12:00")); assertEquals(listOf("a"), store.due(at("2027-01-01T08:00")).texts()); assertNull(store.all().entries[0].repeat); assertEquals(Due(emptyList(), null), store.due(at("2027-01-01T08:01"))) }
    @Test fun onceStaysForItsDay() {
        store.put(e("a", Type.ROUTINE, Repeat(Kind.ONCE, six, date = day))); store.due(at("2026-12-30T12:00")); assertEquals(listOf("a"), store.due(at("2026-12-30T18:00")).texts()); assertTrue("can still be suggested", store.all().entries[0].isDue(day))
        assertEquals("only shows once", Due(emptyList(), null), store.due(at("2026-12-30T18:01"))); store.due(at("2026-12-31T08:00")); assertNull(store.all().entries[0].repeat)
    }
    @Test fun afterAPause() { store.put(e("a", repeat = daily)); store.put(e("once", repeat = Repeat(Kind.ONCE, six, date = day))); store.due(at("2026-12-30T12:00")); assertEquals(Due(store.all().entries.takeLast(1), at("2026-12-31T18:00")), store.due(at("2026-12-30T20:00"), quiet = true)) }
    @Test fun backupsReplaceEverything() { val id = store.put(e("a", Type.ROUTINE, daily)); store.tick(id, day, true); val all = store.all(); store.load(Contents(emptyList())); assertEquals(Contents(emptyList()), store.all()); store.load(Backup.read(Backup.write(all))); assertEquals(all, store.all()); assertTrue(store.put(e("new")) > id) }
}
