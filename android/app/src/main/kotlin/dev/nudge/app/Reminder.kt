package dev.nudge.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.concurrent.thread

/** One alarm is set at a time, for whichever reminder is next. */
object Reminder {
    const val ENTRY = "entry"
    private const val CHANNEL = "reminders"

    /** Shows the reminders that are due, then sets the alarm for the next one. Android forgets alarms after a restart, so this also runs then. */
    @Synchronized fun sync(app: NudgeApp) {
        Watcher.sync(app)
        val alarms = app.getSystemService(AlarmManager::class.java)
        val alarm = PendingIntent.getBroadcast(app, 0, Intent(app, WakeReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (app.paused) return alarms.cancel(alarm)
        val due = app.store.due(LocalDateTime.now()); due.show.forEach { show(app, it) }
        if (due.next == null) alarms.cancel(alarm) else alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due.next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), alarm)
    }

    /** What was missed while paused stays quiet, apart from reminders that only come once. */
    @Synchronized fun pause(app: NudgeApp, on: Boolean) { if (!on && app.paused) app.store.due(LocalDateTime.now(), quiet = true).show.forEach { show(app, it) }; app.paused = on }

    private fun show(app: NudgeApp, e: Entry) {
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val b = Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.icon_notification).setColor(0xFF3B2A55.toInt()).setContentTitle(e.text).setContentText(e.note ?: e.type.one)
            .setCategory(Notification.CATEGORY_REMINDER).setAutoCancel(true).setContentIntent(PendingIntent.getActivity(app, 0, opening(app, e.id), flags))
        if (e.type.daily) {
            // Ticks the day it was shown, even if I tap it after midnight.
            val done = Intent(app, DoneReceiver::class.java).setData(Uri.parse("nudge:${e.id}")).putExtra(ENTRY, e.id).putExtra("day", "${LocalDate.now()}")
            b.addAction(Notification.Action.Builder(null, "Done", PendingIntent.getBroadcast(app, 0, done, flags)).build())
        }
        manager.notify(e.id.toInt(), b.build())
    }

    /** Opens an entry. The address does nothing but keep each entry's tap separate. */
    fun opening(context: Context, entry: Long): Intent = Intent(context, MainActivity::class.java).setData(Uri.parse("nudge:$entry")).putExtra(ENTRY, entry)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    fun clear(context: Context, entry: Long) = context.getSystemService(NotificationManager::class.java).cancel(entry.toInt())
}

/** Runs for the alarms, and after a restart, an update or a clock change. */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as NudgeApp; val pending = goAsync()
        thread { try { Reminder.sync(app) } finally { pending.finish() } }
    }
}

/** The Done button on a reminder. */
class DoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as NudgeApp; val id = intent.getLongExtra(Reminder.ENTRY, 0); val day = LocalDate.parse(intent.getStringExtra("day") ?: return); val pending = goAsync()
        app.change({ it.tick(id, day, true) }, { pending.finish() }) { Reminder.clear(app, id); pending.finish() }
    }
}
