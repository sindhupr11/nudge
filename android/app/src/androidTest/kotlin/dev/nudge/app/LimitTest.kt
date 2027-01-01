package dev.nudge.app

import android.content.Intent
import android.os.SystemClock
import androidx.compose.ui.test.*
import org.junit.Assert.*
import org.junit.Test

/** The real thing: stays on another app for too long, and waits for the page. Uses Android's settings, which every phone has. */
class LimitTest : OnPhone() {
    private val other = "com.android.settings"
    private fun open() = shell("am start -a android.settings.SETTINGS")
    private fun front() = shell("dumpsys activity activities").lines().firstOrNull { "topResumedActivity" in it || "ResumedActivity:" in it }.orEmpty()
    private fun waitFor(what: String, seconds: Int = 10): Long { val from = SystemClock.elapsedRealtime(); while (what !in front()) { check(SystemClock.elapsedRealtime() - from < seconds * 1_000) { "Still showing ${front()}" }; Thread.sleep(100) }; return SystemClock.elapsedRealtime() - from }
    private fun limit(minutes: Int) { app.store.put(Limit(other, "Settings", minutes)); Reminder.sync(app); Thread.sleep(2_500) }

    /** With a "minute" of 4 seconds. */
    @Test fun nudgesAfterEachSittingAndLetsMeCarryOn() {
        Watcher.minute = 4_000; val read = add(Type.ACTIVITY, "Read ten pages"); add(Type.ACTIVITY, "Water the plants"); add(Type.ROUTINE, "Hidden"); add(Type.ROUTINE, "Skincare", Repeat(Kind.DAYS, java.time.LocalTime.of(21, 0))); shell("input keyevent HOME"); app.nudged(other); limit(1)
        open(); waitFor(other); Thread.sleep(1_500); assertTrue("too soon", other in front()); println("nudged after ${waitFor("CoverActivity")} ms more"); see("That's 1 min of Settings"); see("Water the plants"); see("Skincare"); ui.onAllNodesWithText("Hidden").assertCountEquals(0); shot("cover")
        tap("Continue Settings"); waitFor(other); Thread.sleep(2_000); assertTrue("carries on: ${front()}", other in front()); println("again after ${waitFor("CoverActivity")} ms more")
        shell("input keyevent BACK"); waitFor(other); waitFor("CoverActivity"); tap("Go to home screen"); Thread.sleep(1_500); assertFalse(front(), "CoverActivity" in front() || other in front())
        open(); waitFor(other); waitFor("CoverActivity"); tap("Open activities"); see("Add activity"); see("Read ten pages"); open(); waitFor(other); waitFor("CoverActivity"); tap("Open routines"); see("Add routine"); see("Hidden"); open(); waitFor(other); waitFor("CoverActivity"); tap("Read ten pages"); see("Archive"); assertTrue(front(), "MainActivity" in front()); assertTrue(app.store.all().entries.any { it.id == read }); shell("input keyevent HOME")
    }

    @Test fun leavesItAloneBeforeTheLimitAndCountsTheTime() {
        val time = Screentime(app); fun now() = System.currentTimeMillis().let { time.now(it).total(other, it) }
        shell("input keyevent HOME"); Thread.sleep(1_000); val before = now(); limit(1_440); val from = SystemClock.elapsedRealtime(); open(); waitFor(other); Thread.sleep(6_000); assertTrue(front(), other in front()); shell("input keyevent HOME"); Thread.sleep(1_500); val took = SystemClock.elapsedRealtime() - from
        val counted = now() - before; println("counted $counted of $took ms"); assertTrue("$counted of $took", counted in 5_500..took); assertEquals("counting afresh gives the same", now(), Screentime(app).run { val at = System.currentTimeMillis(); now(at).total(other, at) })
    }

    /** Really on screen, and not only added: Android's settings hide other apps' windows. */
    private fun bubble() = shell("dumpsys window windows").split("\n  Window #").any { "Nudge bubble" in it.lineSequence().first() && "isVisible=true" in it }
    private fun waitForBubble(on: Boolean) { val from = SystemClock.elapsedRealtime(); while (bubble() != on) { check(SystemClock.elapsedRealtime() - from < 6_000) { "Bubble still ${if (on) "missing" else "there"}" }; Thread.sleep(100) } }
    /** Over the clock app. */
    @Test fun showsTheBubbleOnlyOverTheApp() {
        val show = "android.intent.action.SHOW_ALARMS"; val clock = shell("cmd package resolve-activity --brief -a $show").trim().lines().last().substringBefore('/'); val l = Limit(clock, "Clock", 1_440); fun openClock() { shell("am start -a $show"); waitFor(clock) }
        shell("input keyevent HOME"); app.store.put(l); Reminder.sync(app); Thread.sleep(2_500); assertFalse(bubble()); openClock(); waitForBubble(true); Thread.sleep(500); shot("bubble"); shell("input keyevent HOME"); waitForBubble(false)
        openClock(); waitForBubble(true); app.store.put(l.copy(on = false)); Reminder.sync(app); waitForBubble(false); shell("input keyevent HOME")
    }
    @Test fun keepsTheReelsForToday() { val before = app.reels(); app.sawReel(); app.sawReel(); assertEquals(before + 2, app.reels()) }
}
