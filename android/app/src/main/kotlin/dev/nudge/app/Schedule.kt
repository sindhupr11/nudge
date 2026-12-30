package dev.nudge.app

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

// Nothing here uses Android, so it's tested on the computer.

enum class Kind { ONCE, DAYS, GAP, HOURS }

/**
 * When to remind me about an entry.
 * ONCE uses [date]. DAYS uses [days]. GAP is every [every] days, counted from [date]. HOURS is every [every] hours, from [time] until [end], each day.
 */
data class Repeat(val kind: Kind, val time: LocalTime, val days: Set<DayOfWeek> = EVERY_DAY, val every: Int = 1, val date: LocalDate? = null, val end: LocalTime? = null) {
    init {
        require(days.isNotEmpty() && every >= 1)
        if (kind == Kind.ONCE || kind == Kind.GAP) requireNotNull(date)
        if (kind == Kind.GAP) require(every <= 365)
        if (kind == Kind.HOURS) { require(every <= 23); require(requireNotNull(end) > time) }
    }

    /** Whether this day is one of its days. */
    fun isOn(day: LocalDate) = when (kind) {
        Kind.ONCE -> day == date
        Kind.DAYS -> day.dayOfWeek in days
        Kind.GAP -> day >= date!! && ChronoUnit.DAYS.between(date, day) % every == 0L
        Kind.HOURS -> true
    }

    /** The first time after [now], or null if there isn't one. */
    fun after(now: LocalDateTime): LocalDateTime? {
        if (kind == Kind.ONCE) return date!!.atTime(time).takeIf { it > now }
        // Far enough ahead for the longest gap.
        val from = if (kind == Kind.GAP) maxOf(now.toLocalDate(), date!!) else now.toLocalDate()
        return (0L..maxOf(7L, every.toLong())).asSequence().map(from::plusDays).filter(::isOn).flatMap(::times).firstOrNull { it > now }
    }

    private fun times(day: LocalDate): List<LocalDateTime> = if (kind != Kind.HOURS) listOf(day.atTime(time)) else
        generateSequence(day.atTime(time)) { it.plusHours(every.toLong()) }.takeWhile { it <= day.atTime(end) }.toList()

    /** Such as "Mon, Wed at 18:00". */
    fun label(show: (LocalTime) -> String = { "$it" }, showDay: (LocalDate) -> String = { "$it" }) = when (kind) {
        Kind.ONCE -> "${showDay(date!!)} at ${show(time)}"
        Kind.DAYS -> "${if (days.size == 7) "Every day" else days.sorted().joinToString { it.short }} at ${show(time)}"
        Kind.GAP -> "${if (every == 1) "Every day" else "Every $every days"} at ${show(time)}"
        Kind.HOURS -> "Every ${if (every == 1) "hour" else "$every hours"}, ${show(time)} to ${show(end!!)}"
    }

    companion object { val EVERY_DAY = DayOfWeek.entries.toSet() }
}

val DayOfWeek.short get() = name.take(3).lowercase().replaceFirstChar(Char::uppercase)
/** Days as one number, with Monday as 1, Tuesday as 2, Wednesday as 4 and so on. */
val Set<DayOfWeek>.bits get() = sumOf { 1 shl it.ordinal }
fun Int.toDays() = DayOfWeek.entries.filter { this and (1 shl it.ordinal) != 0 }.toSet()

/** Whether to show a reminder now, and when the next one is. */
data class Plan(val show: Boolean, val next: LocalDateTime?)

/**
 * Safe to run any number of times: a reminder shows once, then moves to its next time.
 * If the phone was off, it shows one late reminder that day, never a pile of old ones.
 * One that only happens once still shows on a later day, because it won't come again.
 */
fun plan(planned: LocalDateTime?, r: Repeat, now: LocalDateTime): Plan {
    val next = r.after(now)
    if (planned == null || planned > now) return Plan(false, next) // new, not due yet, or the clock was moved back
    return Plan(planned.toLocalDate() == now.toLocalDate() || r.kind == Kind.ONCE, next)
}
