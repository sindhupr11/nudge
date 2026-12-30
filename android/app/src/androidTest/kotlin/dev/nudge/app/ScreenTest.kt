package dev.nudge.app

import android.Manifest
import android.app.Instrumentation
import android.app.Notification
import android.app.NotificationManager
import android.app.UiAutomation
import android.content.Intent
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What both kinds of phone test need. */
open class OnPhone {
    @get:Rule val ui = createEmptyComposeRule()
    protected val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    protected val app = instrumentation.targetContext.applicationContext as NudgeApp
    protected val robot: UiAutomation get() = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    protected val notifications: NotificationManager = app.getSystemService(NotificationManager::class.java)
    protected val today: LocalDate = LocalDate.now()
    protected var screen: ActivityScenario<MainActivity>? = null

    protected fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(robot.executeShellCommand(command)).use { it.readBytes().decodeToString() }
    protected fun allow(on: Boolean) { val to = if (on) "allow" else "ignore"; shell("appops set ${app.packageName} GET_USAGE_STATS $to"); shell("appops set ${app.packageName} SYSTEM_ALERT_WINDOW $to") }
    @Before fun clean() {
        check(app.packageName.endsWith(".test")) { "These tests clear all data, so they only run in the test app" }
        robot.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS); allow(true)
        app.store.load(Contents(emptyList())); app.paused = false; app.forgetNudges(); Watcher.minute = 60_000; notifications.cancelAll()
    }
    @After fun end() { Watcher.minute = 60_000; screen?.close(); app.store.load(Contents(emptyList())); Reminder.sync(app) }

    protected fun launch() { screen = ActivityScenario.launch(MainActivity::class.java); see("Settings") }
    protected fun add(type: Type, text: String, repeat: Repeat? = null) = app.store.put(Entry(0, type, text, repeat = repeat))
    protected fun see(text: String, seconds: Int = 5) = ui.waitUntil("\"$text\" shows", seconds * 1_000L) { runCatching { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false) }
    protected fun gone(text: String) = ui.waitUntil(5_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
    /** Waits until it stops moving, because the keyboard carries the buttons along as it slides in. */
    protected fun tap(text: String) {
        see(text); fun place() = ui.onAllNodesWithText(text).onFirst().fetchSemanticsNode().boundsInRoot
        var last = place(); var still = 0; val from = android.os.SystemClock.elapsedRealtime()
        while (still < 3 && android.os.SystemClock.elapsedRealtime() - from < 3_000) { Thread.sleep(100); val now = place(); if (now == last) still++ else still = 0; last = now }
        ui.onAllNodesWithText(text).onFirst().performClick()
    }
    protected fun scrollTap(text: String) { see(text); ui.onAllNodesWithText(text).onFirst().performScrollTo().performClick() }
    protected fun type(box: String, text: String) { see(box); ui.onNode(hasText(box) and hasSetTextAction()).performTextReplacement(text) }
    protected fun back() = ui.onNodeWithContentDescription("Back").performClick()
    protected fun stored(test: (Contents) -> Boolean) = ui.waitUntil(5_000) { test(app.store.all()) }
    protected fun shot(name: String) { runCatching { ui.waitForIdle() }; Thread.sleep(500); robot.takeScreenshot().let { b -> File(app.getExternalFilesDir(null), "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } } }
}

/** Taps through the real screens. */
class ScreenTest : OnPhone() {
    private fun entry() = app.store.all().entries.last()

    @Test fun addingEachType() {
        launch(); ui.onAllNodesWithText("Goals").assertCountEquals(0); tap("Activities"); see("Add activity"); tap("Add activity"); tap("Save"); see("Write what it is"); type("Activity, such as Water the plants", " Call a friend "); shot("new-entry"); tap("Save"); see("Call a friend"); assertEquals(Entry(entry().id, Type.ACTIVITY, "Call a friend"), entry())
        tap("Routines"); gone("Call a friend"); tap("Add routine"); type("Routine, such as Skincare at night", "Read"); type("Note (optional)", "ten pages"); scrollTap("Notify me"); scrollTap("Some days"); tap("Save"); see("Pick at least one day"); scrollTap("Mon"); scrollTap("Tue"); shot("reminder"); tap("Save"); stored { it.entries.size == 2 }
        assertEquals(Entry(entry().id, Type.ROUTINE, "Read", "ten pages", repeat = Repeat(Kind.DAYS, LocalTime.of(9, 0), 3.toDays())), entry())
        tap("Activities"); tap("Call a friend"); tap("Edit"); tap("Routine"); tap("Save"); stored { it.entries.first().type == Type.ROUTINE }; back(); gone("Call a friend"); tap("Routines"); see("Call a friend")
    }
    @Test fun everyKindOfReminder() {
        add(Type.ACTIVITY, "x"); launch(); tap("Activities"); tap("x"); tap("Edit"); scrollTap("Notify me"); scrollTap("Every few hours"); type("Hours between", "24"); tap("Save"); see("Enter a number of hours from 1 to 23"); type("Hours between", "3"); scrollTap("Until ${timeText(LocalTime.of(18, 0))}"); see("Cancel"); tap("OK"); tap("Save"); stored { it.entries[0].repeat == Repeat(Kind.HOURS, LocalTime.of(9, 0), every = 3, end = LocalTime.of(18, 0)) }
        see("Reminds you: Every 3 hours, ${timeText(LocalTime.of(9, 0))} to ${timeText(LocalTime.of(18, 0))}"); tap("Edit"); scrollTap("Every few days"); tap("Save"); stored { it.entries[0].repeat?.kind == Kind.GAP && it.entries[0].repeat?.every == 3 }; see("Edit"); tap("Edit"); scrollTap("Once"); scrollTap(dayName(entry().repeat!!.date!!)); see("Cancel"); tap("Cancel"); tap("Every day"); tap("Save"); stored { it.entries[0].repeat == Repeat(Kind.DAYS, LocalTime.of(9, 0)) }
        see("Edit"); tap("Edit"); scrollTap("Notify me"); tap("Save"); stored { it.entries[0].repeat == null }; see("No reminder")
    }
    @Test fun tickingForToday() {
        val id = add(Type.ROUTINE, "Skincare"); add(Type.ROUTINE, "Make the bed"); add(Type.ROUTINE, "Laundry", Repeat(Kind.DAYS, LocalTime.of(9, 0), setOf(today.plusDays(2).dayOfWeek))); add(Type.ACTIVITY, "Read"); launch(); see("0 of 2 done"); see("Not today"); ui.onAllNodesWithText("Read").assertCountEquals(0)
        ui.onNodeWithContentDescription("Skincare, done today").performClick(); see("1 of 2 done"); assertEquals(listOf(Tick(id, today)), app.store.all().ticks); shot("routines"); tap("Skincare"); see("Not done yet"); shot("entry"); tap("Not done yet"); see("Done today"); stored { it.ticks.isEmpty() }; tap("Done today"); stored { it.ticks.size == 1 }
        back(); tap("Activities"); see("Read"); shot("activities")
    }
    @Test fun archivingAndDeleting() {
        add(Type.ACTIVITY, "Old one"); add(Type.ACTIVITY, "Water the plants"); launch(); tap("Activities"); tap("Old one"); tap("Archive"); see("Archived"); see("Archived (1)"); tap("Undo"); see("Old one"); tap("Old one"); tap("Archive"); tap("Archived (1)"); tap("Old one"); tap("Put back"); see("Nothing here."); back()
        tap("Old one"); tap("Edit"); tap("Delete"); see("Deleted Old one"); gone("Old one"); tap("Undo"); see("Old one"); assertEquals(2, app.store.all().entries.size)
    }
    @Test fun aHalfFilledFormSurvivesTurningAndAsks() {
        launch(); tap("Add routine"); type("Routine, such as Skincare at night", "Something"); screen!!.recreate(); see("Something"); back(); see("Discard changes?"); tap("Keep editing"); see("Something"); back(); tap("Discard"); see("Add routine"); assertTrue(app.store.all().entries.isEmpty())
    }
    @Test fun changingLimits() {
        app.store.put(Limit(INSTAGRAM, "Instagram", 30)); launch(); tap("Limits"); see("30 min at a time"); ui.waitUntil(15_000) { ui.onAllNodesWithText(" this time · ", substring = true).fetchSemanticsNodes().isNotEmpty() }; shot("limits"); tap("Instagram"); type("Minutes at a time", "0"); see("Enter a number from 1 to 1440"); type("Minutes at a time", "75"); tap("Save"); see("1 h 15 min at a time")
        ui.onNodeWithContentDescription("Limit Instagram").performClick(); stored { !it.limits[0].on }; ui.waitUntil(5_000) { notifications.activeNotifications.isEmpty() }
        tap("Instagram"); tap("Remove"); see("Removed Instagram"); tap("Undo"); see("Instagram"); tap("Add app"); see("Add app"); ui.waitUntil(10_000) { ui.onAllNodes(hasClickAction()).fetchSemanticsNodes().size > 3 }; ui.onAllNodesWithText("Nudge test").assertCountEquals(0)
    }
    @Test fun saysWhatsMissing() {
        allow(false); app.store.put(Limit(INSTAGRAM, "Instagram", 30)); launch(); tap("Limits"); see("Let Nudge see how long apps are open"); shot("setup"); ui.waitUntil(15_000) { // Android can hold these back for 10 seconds
            notifications.activeNotifications.any { it.notification.extras.getString("android.title") == "Time limits aren't working" } }
        allow(true); ui.waitUntil(15_000) { notifications.activeNotifications.any { it.notification.extras.getString("android.title") == "Time limits are on" } }
    }
    @Test fun settings() { add(Type.ROUTINE, "x", Repeat(Kind.DAYS, LocalTime.of(9, 0))); launch(); tap("Settings"); shot("settings"); tap("Pause all reminders"); ui.waitUntil(5_000) { app.paused }; back(); see("Reminders are paused"); tap("Start them again"); gone("Reminders are paused"); assertFalse(app.paused) }

    private fun shown() = notifications.activeNotifications.filter { it.id != Int.MAX_VALUE && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
    /** Uses a real alarm, a minute or less away. */
    @Test fun aRealReminderAndItsDoneButton() {
        val soon = LocalDateTime.now().plusSeconds(4).withNano(0); val habit = add(Type.ROUTINE, "Read", Repeat(Kind.ONCE, soon.toLocalTime(), date = soon.toLocalDate())); val idea = add(Type.ACTIVITY, "Plants", Repeat(Kind.ONCE, soon.toLocalTime(), date = soon.toLocalDate())); Reminder.sync(app); assertEquals(0, shown().size)
        ui.waitUntil(20_000) { shown().size == 2 }; assertNull(shown().single { it.id == idea.toInt() }.notification.actions)
        shown().single { it.id == habit.toInt() }.notification.actions.single().actionIntent.send(); stored { it.ticks == listOf(Tick(habit, today)) }; ui.waitUntil(5_000) { shown().size == 1 }
        screen = ActivityScenario.launch(Reminder.opening(app, idea)); see("Plants"); see("Archive")
    }
}
