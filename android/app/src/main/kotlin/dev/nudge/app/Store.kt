package dev.nudge.app

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** The same thing underneath, with a tab each. [daily] ones can be ticked for the day. */
enum class Type(val one: String, val many: String, val daily: Boolean = false) { ROUTINE("Routine", "Routines", true), ACTIVITY("Activity", "Activities");
    val tab get() = many.lowercase()
}
enum class Status { ACTIVE, ARCHIVED }

/** [repeat] is when to remind me, if at all. */
data class Entry(val id: Long, val type: Type, val text: String, val note: String? = null, val status: Status = Status.ACTIVE, val added: LocalDate = LocalDate.now(), val repeat: Repeat? = null) {
    init { require(text.isNotBlank()) }
    /** Whether it has a reminder that day, before or after now. */
    fun isDue(day: LocalDate) = repeat?.isOn(day) == true
    /** A routine for Mondays isn't for Tuesday. */
    fun isFor(day: LocalDate) = type.daily && (repeat == null || repeat.kind == Kind.ONCE || repeat.isOn(day))
}
data class Tick(val entry: Long, val day: LocalDate)
/** [minutes] is how long at a time. */
data class Limit(val app: String, val name: String, val minutes: Int, val on: Boolean = true) { init { require(minutes in 1..1440 && app.isNotBlank() && name.isNotBlank()) } }

/** Everything in the app. Entries are oldest first. */
data class Contents(val entries: List<Entry>, val ticks: List<Tick> = emptyList(), val limits: List<Limit> = emptyList())

/** The reminders to show now, and when to check again. */
data class Due(val show: List<Entry>, val next: LocalDateTime?)

const val INSTAGRAM = "com.instagram.android"

/** The file still has the app's first name, so nothing is lost. */
class Store(context: Context, name: String = "terminal.db") : SQLiteOpenHelper(context, name, null, VERSION) {
    companion object { const val VERSION = 3 }

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)
    override fun onCreate(db: SQLiteDatabase) {
        listOf(
            // "suggest" was used before version 1.2, when any entry could come up after too long on an app.
            // The columns from "kind" on are the reminder. All empty when it's off. "next" is when it's due.
            """CREATE TABLE entries (id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL, text TEXT NOT NULL, note TEXT, suggest INTEGER NOT NULL, status TEXT NOT NULL, added TEXT NOT NULL,
                kind TEXT, time TEXT, days INTEGER, every INTEGER, date TEXT, end_time TEXT, next TEXT)""",
            "CREATE TABLE ticks (entry_id INTEGER NOT NULL REFERENCES entries(id) ON DELETE CASCADE, day TEXT NOT NULL, PRIMARY KEY (entry_id, day))",
            "CREATE TABLE limits (app TEXT PRIMARY KEY, name TEXT NOT NULL, minutes INTEGER NOT NULL, is_on INTEGER NOT NULL)",
        ).forEach(db::execSQL)
        write(db, Limit(INSTAGRAM, "Instagram", 30))
    }
    /** Never deletes anything. */
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        // There used to be ideas, goals and habits too.
        if (old < 3) { db.execSQL("UPDATE entries SET type='ACTIVITY' WHERE type IN ('IDEA', 'GOAL')"); db.execSQL("UPDATE entries SET type='ROUTINE' WHERE type='HABIT'"); db.execSQL("UPDATE entries SET status='ARCHIVED' WHERE status='ACHIEVED'") }
    }

    fun all(): Contents = transact { db ->
        Contents(db.rows("SELECT * FROM entries ORDER BY id") { it.entry() }, db.rows("SELECT entry_id, day FROM ticks ORDER BY day, entry_id") { Tick(it.getLong(0), LocalDate.parse(it.getString(1))) }, limits())
    }
    fun limits(): List<Limit> = readableDatabase.rows("SELECT app, name, minutes, is_on FROM limits ORDER BY name COLLATE NOCASE, app") { Limit(it.getString(0), it.getString(1), it.getInt(2), it.getInt(3) == 1) }

    /** Adds an entry, or changes one when it has an id. A changed reminder starts from its next time. */
    fun put(e: Entry): Long = transact { db ->
        val old = if (e.id == 0L) null else all().entries.firstOrNull { it.id == e.id }
        val v = values(e); if (old == null || old.repeat != e.repeat || old.status != e.status) v.putNull("next")
        if (old == null) db.insertOrThrow("entries", null, v) else { db.update("entries", v, "id=?", arrayOf("${e.id}")); e.id }
    }
    fun mark(id: Long, status: Status) { put(all().entries.first { it.id == id }.copy(status = status)) }

    /** Gives back what's needed to undo it. */
    fun delete(id: Long): () -> Unit = transact { db ->
        val all = all(); val e = all.entries.first { it.id == id }; val ticks = all.ticks.filter { it.entry == id }
        db.delete("entries", "id=?", arrayOf("$id"));
        { transact { d -> d.insertOrThrow("entries", null, values(e)); ticks.forEach { write(d, it) } } }
    }

    /** Does nothing for an entry that's gone, because its notification may still have been showing. */
    fun tick(id: Long, day: LocalDate, done: Boolean) = transact { db ->
        if (!done) db.delete("ticks", "entry_id=? AND day=?", arrayOf("$id", "$day"))
        else if (all().entries.any { it.id == id }) write(db, Tick(id, day))
    }

    fun put(l: Limit) = write(writableDatabase, l)
    fun deleteLimit(l: Limit): () -> Unit { writableDatabase.delete("limits", "app=?", arrayOf(l.app)); return { put(l) } }

    /**
     * Finds what's due and moves each of those to its next time. One that only happens once is turned off when its day is over.
     * With [quiet], old times are skipped without showing, for when reminders were paused.
     */
    fun due(now: LocalDateTime, quiet: Boolean = false): Due = transact { db ->
        val show = ArrayList<Entry>(); val done = db.rows("SELECT entry_id FROM ticks WHERE day='${now.toLocalDate()}'") { it.getLong(0) }.toSet()
        val planned = db.rows("SELECT * FROM entries WHERE kind IS NOT NULL AND status='ACTIVE' ORDER BY id") { c -> c.entry() to c.words("next")?.let(LocalDateTime::parse) }
        val next = planned.mapNotNull { (e, at) ->
            val p = plan(at, e.repeat!!, now); val once = e.repeat.kind == Kind.ONCE
            // Checked now, so one I ticked in between stays quiet.
            if (p.show && (once || !quiet) && !(e.type.daily && e.id in done)) show += e
            if (p.next == null && e.repeat.date!! < now.toLocalDate()) db.update("entries", values(e.copy(repeat = null)).apply { putNull("next") }, "id=?", arrayOf("${e.id}"))
            else if (p.next != at) db.execSQL("UPDATE entries SET next=? WHERE id=?", arrayOf<Any?>(p.next?.toString(), e.id))
            p.next
        }.minOrNull()
        Due(show, next)
    }

    /** Replaces everything. */
    fun load(c: Contents) = transact { db ->
        listOf("ticks", "entries", "limits").forEach { db.delete(it, null, null) }
        c.entries.forEach { db.insertOrThrow("entries", null, values(it)) }; c.ticks.forEach { write(db, it) }; c.limits.forEach { write(db, it) }
    }

    private fun values(e: Entry) = ContentValues().apply {
        if (e.id != 0L) put("id", e.id)
        put("type", e.type.name); put("text", e.text.trim()); put("note", e.note); put("suggest", 1); put("status", e.status.name); put("added", "${e.added}")
        val r = e.repeat; put("kind", r?.kind?.name); put("time", r?.time?.toString()); put("days", r?.days?.bits); put("every", r?.every); put("date", r?.date?.toString()); put("end_time", r?.end?.toString())
    }
    private fun write(db: SQLiteDatabase, t: Tick) = db.execSQL("INSERT OR IGNORE INTO ticks (entry_id, day) VALUES (?, ?)", arrayOf<Any>(t.entry, "${t.day}"))
    private fun write(db: SQLiteDatabase, l: Limit) = db.execSQL("INSERT OR REPLACE INTO limits (app, name, minutes, is_on) VALUES (?, ?, ?, ?)", arrayOf<Any>(l.app, l.name, l.minutes, if (l.on) 1 else 0))

    private fun Cursor.words(name: String): String? = getString(getColumnIndexOrThrow(name))
    private fun Cursor.number(name: String) = getInt(getColumnIndexOrThrow(name))
    private fun Cursor.entry() = Entry(getLong(getColumnIndexOrThrow("id")), Type.valueOf(words("type")!!), words("text")!!, words("note"), Status.valueOf(words("status")!!), LocalDate.parse(words("added")),
        words("kind")?.let { Repeat(Kind.valueOf(it), LocalTime.parse(words("time")), number("days").toDays(), number("every"), words("date")?.let(LocalDate::parse), words("end_time")?.let(LocalTime::parse)) })
    private fun <T> SQLiteDatabase.rows(sql: String, read: (Cursor) -> T): List<T> = rawQuery(sql, null).use { c -> buildList { while (c.moveToNext()) add(read(c)) } }
    private fun <T> transact(work: (SQLiteDatabase) -> T): T { val db = writableDatabase; db.beginTransaction(); try { return work(db).also { db.setTransactionSuccessful() } } finally { db.endTransaction() } }
}
