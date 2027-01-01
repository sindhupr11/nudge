package dev.nudge.app

import dev.nudge.app.Did.*
import org.junit.Assert.*
import org.junit.Test

class UsageTest {
    private fun usage(from: Long, vararg m: Moment) = Usage(from).apply { m.forEach(::add) }
    private fun Usage.check(now: Long, total: Long, open: Boolean) { assertEquals(total, total("ig", now)); assertEquals(open, isOpen("ig")) }

    @Test fun nothingYet() = usage(0).check(100, 0, false)
    @Test fun openAndClose() { usage(0, Moment(10, RESUMED, "ig", "a")).check(40, 30, true); usage(0, Moment(10, RESUMED, "ig", "a"), Moment(30, PAUSED, "ig", "a"), Moment(31, STOPPED, "ig", "a"), Moment(50, RESUMED, "ig", "a"), Moment(55, PAUSED, "ig", "a")).check(99, 25, false) }
    @Test fun movingBetweenItsPages() = usage(0, Moment(10, RESUMED, "ig", "a"), Moment(20, PAUSED, "ig", "a"), Moment(20, RESUMED, "ig", "b"), Moment(21, STOPPED, "ig", "a")).check(30, 20, true)
    @Test fun twoCopiesOfOnePage() = usage(0, Moment(10, RESUMED, "ig", "a"), Moment(20, PAUSED, "ig", "a"), Moment(20, RESUMED, "ig", "a"), Moment(22, STOPPED, "ig", "a")).check(30, 20, true)
    @Test fun aCrash() = usage(0, Moment(10, RESUMED, "ig", "a"), Moment(25, STOPPED, "ig", "a"), Moment(26, RESUMED, "home", "h")).check(90, 15, false)
    @Test fun aCrashAfterComingBack() = usage(0, Moment(0, RESUMED, "ig", "a"), Moment(5_000, PAUSED, "ig", "a"), Moment(6_000, RESUMED, "ig", "a"), Moment(30_000, STOPPED, "ig", "a")).check(90_000, 29_000, false)
    @Test fun screenOff() { usage(0, Moment(10, RESUMED, "ig", "a"), Moment(20, SCREEN_OFF)).check(90, 10, false); usage(0, Moment(10, RESUMED, "ig", "a"), Moment(20, SCREEN_OFF), Moment(50, SCREEN_ON)).check(60, 20, true) }
    @Test fun switchedOff() = usage(0, Moment(10, RESUMED, "ig", "a"), Moment(20, SHUTDOWN), Moment(80, RESUMED, "home", "h")).check(90, 10, false)
    @Test fun openOverMidnight() { usage(100, Moment(60, RESUMED, "ig", "a")).check(130, 30, true); usage(100, Moment(60, RESUMED, "ig", "a"), Moment(130, PAUSED, "ig", "a")).check(200, 30, false); usage(100, Moment(60, RESUMED, "ig", "a"), Moment(90, PAUSED, "ig", "a")).check(200, 0, false) }
    @Test fun otherAppsDontCount() = usage(0, Moment(10, RESUMED, "ig", "a"), Moment(20, PAUSED, "ig", "a"), Moment(20, RESUMED, "yt", "a")).run { check(60, 10, false); assertEquals(40, total("yt", 60)) }
    @Test fun splitScreenCountsBoth() = usage(0, Moment(10, RESUMED, "ig", "a"), Moment(20, RESUMED, "yt", "a")).check(60, 50, true)
    @Test fun outOfOrder() = usage(0, Moment(20, RESUMED, "ig", "a"), Moment(15, RESUMED, "yt", "a")).check(30, 10, true)
    private val min = 60_000L
    private fun Usage.sat(now: Long) = sitting("ig", now * min) / min
    private fun Usage.since(now: Long) = sinceNudge("ig", now * min) / min
    private fun Usage.go(at: Long, did: Did, app: String = "ig") = add(Moment(at * min, did, app, "a"))
    @Test fun oneSitting() = Usage(0).run { assertEquals(0, sat(5)); go(10, RESUMED); assertEquals(20, sat(30)); go(30, PAUSED); assertEquals("a short break", 20, sat(34)); go(34, RESUMED); assertEquals(26, sat(40)); go(40, SCREEN_OFF); go(44, SCREEN_ON); assertEquals(27, sat(45)); go(45, PAUSED); assertEquals(27, sat(49)); assertEquals("a real break", 0, sat(50)); go(50, RESUMED); assertEquals(3, sat(53)) }
    @Test fun aLongScreenOffEndsIt() = Usage(0).run { go(10, RESUMED); go(20, SCREEN_OFF); go(25, SCREEN_ON); assertEquals(1, sat(26)) }
    @Test fun carriesOnAfterANudge() = Usage(0).run { go(0, RESUMED); assertEquals(30, sat(30)); assertEquals(30, since(30)); go(30, NUDGED); go(30, PAUSED); assertEquals(30, sat(31)); assertEquals(0, since(31)); go(31, RESUMED); assertEquals(59, sat(60)); assertEquals(29, since(60)); assertEquals("the day still counts it all", 59 * min, total("ig", 60 * min)) }
    @Test fun aNudgeIsOnlyForItsApp() = Usage(0).run { go(0, RESUMED); go(0, RESUMED, "yt"); go(10, NUDGED, "yt"); assertEquals(15, sat(15)); assertEquals(15, since(15)); assertEquals(15 * min, sitting("yt", 15 * min)); assertEquals(5 * min, sinceNudge("yt", 15 * min)) }
    @Test fun aBreakAfterANudgeStartsBoth() = Usage(0).run { go(0, RESUMED); go(10, NUDGED); go(10, PAUSED); assertEquals(0, sat(15)); assertEquals(0, since(15)); go(16, RESUMED); assertEquals(4, sat(20)); assertEquals(4, since(20)) }
    @Test fun nudgesAddUp() = Usage(0).run { go(0, RESUMED); go(10, NUDGED); go(20, NUDGED); assertEquals(25, sat(25)); assertEquals(5, since(25)) }
    @Test fun sittingOverMidnight() = Usage(100 * min).run { go(90, RESUMED); assertEquals(20, sat(110)); assertEquals(10 * min, total("ig", 110 * min)) }
    @Test fun asWords() = assertEquals(listOf("0 min", "29 min", "1 h", "1 h 5 min"), listOf(59_999L, 30 * 60_000L - 1, 3_600_000L, 65 * 60_000L).map(::spent))
}
