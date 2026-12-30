package dev.nudge.app

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime

class BadBackup(message: String) : Exception(message)

fun count(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"
fun sizeOf(c: Contents) = "${count(c.entries.size, "entry", "entries")} and ${count(c.limits.size, "app limit")}"

object Backup {
    private const val VERSION = 3; private const val FORMAT = "nudge-backup"
    /** From when the app was called Terminal. */
    private const val FIRST_FORMAT = "terminal-backup"
    private const val DAMAGED = "This backup is damaged, so nothing was changed."
    /** What there was before version 3, and what each became. */
    private val OLD = mapOf("IDEA" to "ACTIVITY", "GOAL" to "ACTIVITY", "HABIT" to "ROUTINE", "ACHIEVED" to "ARCHIVED")
    fun fileName() = "nudge-${LocalDate.now()}.json"

    fun write(c: Contents): String {
        fun <T> list(all: List<T>, write: (T) -> JSONObject) = JSONArray(all.map(write))
        // JSONObject leaves out anything that's null.
        return JSONObject().put("format", FORMAT).put("version", VERSION)
            .put("entries", list(c.entries) { e -> JSONObject().put("id", e.id).put("type", e.type.name).put("text", e.text).put("note", e.note).put("status", e.status.name).put("added", "${e.added}")
                .put("remind", e.repeat?.let { r -> JSONObject().put("kind", r.kind.name).put("time", "${r.time}").put("days", r.days.bits).put("every", r.every).put("date", r.date?.toString()).put("end", r.end?.toString()) }) })
            .put("ticks", list(c.ticks) { JSONObject().put("entry", it.entry).put("day", "${it.day}") })
            .put("limits", list(c.limits) { JSONObject().put("app", it.app).put("name", it.name).put("minutes", it.minutes).put("on", it.on) }).toString(1)
    }

    /** Reads and checks all of it. Nothing is saved here. */
    fun read(text: String): Contents {
        val o = try { JSONObject(text) } catch (e: JSONException) { throw BadBackup("This isn't a Nudge backup. Nothing was changed.") }
        if (o.optString("format") !in setOf(FORMAT, FIRST_FORMAT)) throw BadBackup("This isn't a Nudge backup. Nothing was changed.")
        try {
            val version = o.getInt("version")
            if (version > VERSION) throw BadBackup("This backup is from a newer version of Nudge. Update the app first.")
            fun <T> list(name: String, read: (JSONObject) -> T) = o.getJSONArray(name).let { a -> List(a.length()) { read(a.getJSONObject(it)) } }
            fun JSONObject.words(name: String) = if (isNull(name)) null else getString(name)
            val c = Contents(
                list("entries") { e -> Entry(e.getLong("id"), e.getString("type").let { t -> Type.valueOf(OLD[t].takeIf { version < 3 } ?: t) }, e.getString("text"), e.words("note"), e.getString("status").let { s -> Status.valueOf(OLD[s].takeIf { version < 3 } ?: s) }, LocalDate.parse(e.getString("added")),
                    if (e.isNull("remind")) null else e.getJSONObject("remind").let { r -> Repeat(Kind.valueOf(r.getString("kind")), LocalTime.parse(r.getString("time")), r.getInt("days").toDays(), r.getInt("every"), r.words("date")?.let(LocalDate::parse), r.words("end")?.let(LocalTime::parse)) }) },
                list("ticks") { Tick(it.getLong("entry"), LocalDate.parse(it.getString("day"))) },
                list("limits") { Limit(it.getString("app"), it.getString("name"), it.getInt("minutes"), it.getBoolean("on")) })
            val ids = c.entries.map { it.id }.toSet()
            if (ids.size != c.entries.size || ids.any { it <= 0 } || c.ticks.toSet().size != c.ticks.size || c.ticks.any { it.entry !in ids } || c.limits.distinctBy { it.app }.size != c.limits.size) throw BadBackup(DAMAGED)
            return c
        } catch (e: JSONException) { throw BadBackup(DAMAGED) } catch (e: IllegalArgumentException) { throw BadBackup(DAMAGED) } catch (e: DateTimeException) { throw BadBackup(DAMAGED) }
    }
}
