package dev.nudge.app

// Nothing here uses Android, so it's tested on the computer.

/** NUDGED isn't from Android: it's when Nudge's own page came up over the app. */
enum class Did { RESUMED, PAUSED, STOPPED, SCREEN_ON, SCREEN_OFF, SHUTDOWN, NUDGED }

/** Away for this long, and the next time is a new sitting. Shorter breaks, such as answering a message, don't count as stopping. */
const val BREAK = 5 * 60_000L

/** One line of Android's own record of what was on screen. [screen] is one of the app's pages. */
data class Moment(val at: Long, val did: Did, val app: String = "", val screen: String = "")

/** Adds up the time each app was open since [from], and in the current sitting, which can start before that. Give it moments from a while before that, so it knows what was already open. */
class Usage(private val from: Long) {
    private class Page { var open = 0; var paused: Long? = null }
    private val pages = HashMap<String, HashMap<String, Page>>()
    private val totals = HashMap<String, Long>()
    /** [nudged] is what [time] was at the last nudge. */
    private class Sitting(var time: Long = 0, var end: Long = Long.MIN_VALUE / 2, var nudged: Long = 0) { fun restartAfterBreak(at: Long) { if (at - end >= BREAK) { time = 0; nudged = 0 } } }
    private val sittings = HashMap<String, Sitting>()
    private var screenOn = true
    private var last = Long.MIN_VALUE

    fun add(m: Moment) {
        val at = maxOf(m.at, last)
        val open = pages.keys.filter(::isOpen)
        open.forEach { totals[it] = total(it, at); sittings.getOrPut(it) { Sitting() }.run { time += at - last; end = at } }
        last = at
        fun page() = pages.getOrPut(m.app) { HashMap() }.getOrPut(m.screen) { Page() }
        when (m.did) {
            Did.RESUMED -> page().open++
            Did.PAUSED -> page().let { if (it.open > 0) it.open--; it.paused = at }
            // Usually comes just after a pause, sometimes with another copy of the same page already open. On its own, it means the app crashed.
            Did.STOPPED -> page().let { if (it.open > 0 && at - (it.paused ?: Long.MIN_VALUE / 2) > 10_000) it.open--; it.paused = null }
            Did.SCREEN_ON -> screenOn = true
            Did.SCREEN_OFF -> screenOn = false
            Did.SHUTDOWN -> { pages.clear(); screenOn = true }
            Did.NUDGED -> sittings.getOrPut(m.app) { Sitting() }.run { restartAfterBreak(at); nudged = time; end = at }
        }
        pages.keys.forEach { if (it !in open && isOpen(it)) sittings.getOrPut(it) { Sitting() }.restartAfterBreak(at) }
    }

    fun isOpen(app: String) = screenOn && pages[app]?.values?.any { it.open > 0 } == true
    /** Milliseconds in one go, up to [now]. Starts from zero after a break, and carries on after a nudge. */
    fun sitting(app: String, now: Long): Long { val s = sittings[app] ?: return 0; return if (isOpen(app)) s.time + maxOf(0, now - last) else if (now - s.end >= BREAK) 0 else s.time }
    /** The part of [sitting] since the last nudge, which is what the limit is for. */
    fun sinceNudge(app: String, now: Long): Long = maxOf(0, sitting(app, now) - (sittings[app]?.nudged ?: 0))
    /** Milliseconds, up to [now]. */
    fun total(app: String, now: Long): Long = (totals[app] ?: 0) + if (isOpen(app)) maxOf(0, now - maxOf(last, from)) else 0
}

/** "0 min", "12 min" or "1 h 5 min". Never rounded up. */
fun spent(millis: Long): String { val m = millis / 60_000; return if (m < 60) "$m min" else "${m / 60} h" + if (m % 60 > 0) " ${m % 60} min" else "" }
