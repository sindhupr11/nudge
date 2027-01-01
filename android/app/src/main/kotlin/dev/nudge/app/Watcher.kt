package dev.nudge.app

import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/** Android's own record of which apps were on screen. */
class Screentime(context: Context) {
    private val app = context.applicationContext as NudgeApp
    private val stats = context.getSystemService(UsageStatsManager::class.java)
    private var day: LocalDate? = null; private var usage = Usage(0); private var read = 0L; private var full = 0L
    private var recent = emptySet<Moment>()

    /** Only reads what's new, and everything again once a minute in case something was missed. */
    fun now(now: Long = System.currentTimeMillis()): Usage {
        val today = LocalDate.now()
        if (day != today || now < read || now - full > 60_000) {
            val midnight = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            day = today; full = now; usage = Usage(midnight); recent = emptySet(); read = midnight - 6 * 3_600_000L // in case it was already open at midnight
        }
        val from = read - 3_000 // some arrive a little late
        val new = (moments(from, now) + app.nudges().filter { it.at in from..now }).sortedBy { it.at }
        new.filter { it !in recent }.forEach(usage::add)
        recent = new.toSet() + recent.filter { it.at > now - 10_000 }; read = now
        return usage
    }

    private fun moments(from: Long, to: Long): List<Moment> {
        val events = stats.queryEvents(from, to + 1) ?: return emptyList(); val e = UsageEvents.Event()
        return buildList {
            while (events.getNextEvent(e)) {
                val did = when (e.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> Did.RESUMED
                    UsageEvents.Event.ACTIVITY_PAUSED -> Did.PAUSED
                    UsageEvents.Event.ACTIVITY_STOPPED -> Did.STOPPED
                    UsageEvents.Event.SCREEN_INTERACTIVE -> Did.SCREEN_ON
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> Did.SCREEN_OFF
                    UsageEvents.Event.DEVICE_SHUTDOWN, UsageEvents.Event.DEVICE_STARTUP -> Did.SHUTDOWN
                    else -> continue
                }
                add(Moment(e.timeStamp, did, e.packageName.orEmpty(), e.className.orEmpty()))
            }
        }
    }

    companion object {
        fun allowed(c: Context) = c.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
    }
}

/** Runs while a time limit is on. Shows a [Bubble] over an app with a limit, and [CoverActivity] once it's been open for too long at a time. */
class Watcher : Service() {
    private val app get() = application as NudgeApp
    private val scope = CoroutineScope(Dispatchers.Default)
    private val bubble by lazy { Bubble(this) }
    private val screenOn = MutableStateFlow(true)
    private val screen = object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) { screenOn.value = intent.action == Intent.ACTION_SCREEN_ON } }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int { synchronized(this) { fine = working(this); startForeground(ID, note(fine), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) }; return START_STICKY }
    /** What the notification says. Checked and shown together, so an old answer can't replace a newer one. */
    private var fine = true
    private fun check(): Boolean = synchronized(this) { val now = working(this); if (now != fine) { fine = now; getSystemService(NotificationManager::class.java).notify(ID, note(now)) }; now }
    override fun onCreate() {
        super.onCreate()
        screenOn.value = getSystemService(PowerManager::class.java).isInteractive
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }, RECEIVER_NOT_EXPORTED)
        scope.launch { watch() }
    }
    override fun onDestroy() { unregisterReceiver(screen); scope.cancel(); bubble.show(null); super.onDestroy() }

    private suspend fun watch() {
        val time = Screentime(this); var limits = emptyList<Limit>(); var seen = -1
        while (true) {
            screenOn.first { it } // waits here, using no battery, until the screen is on
            var open = false; var text: String? = null
            try {
                if (seen != app.changes.value) { seen = app.changes.value; limits = app.store.limits().filter { it.on } }
                if (check()) {
                    val at = System.currentTimeMillis(); val usage = time.now(at)
                    val apps = limits.filter { usage.isOpen(it.app) }; open = apps.isNotEmpty()
                    val over = apps.firstOrNull { usage.sinceNudge(it.app, at) >= it.minutes * minute }
                    if (over != null) startActivity(CoverActivity.over(this, over, (usage.sitting(over.app, at) / minute).toInt()))
                    else text = apps.firstOrNull()?.let { bubbleText(usage.sitting(it.app, at), usage.total(it.app, at), if (it.app == INSTAGRAM && ReelService.on(this)) app.reels() else null) }
                }
                withContext(Dispatchers.Main) { bubble.show(text) }
            } catch (e: Exception) { Log.w("Nudge", "Couldn't check the time: ${e.javaClass.simpleName}") } // tries again on the next round
            delay(if (open) 1_000 else 2_000)
        }
    }

    /** Android needs this to be showing while the service runs. */
    private fun note(fine: Boolean): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Time limits are on", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.icon_notification).setColor(0xFF3B2A55.toInt()).setOngoing(true)
            .setContentTitle(if (fine) "Time limits are on" else "Time limits aren't working").setContentText(if (fine) null else "Tap to see what's missing.")
            .setContentIntent(PendingIntent.getActivity(this, 1, openingTab(this, "limits"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
    }

    companion object {
        /** Shorter in the tests. */
        @Volatile var minute = 60_000L
        private const val ID = Int.MAX_VALUE // entries use their own numbers, from 1
        private const val CHANNEL = "limits"
        /** Both have to be turned on by hand in Android's settings. */
        fun working(c: Context) = Screentime.allowed(c) && Settings.canDrawOverlays(c)

        /** Starts or stops it to match the limits. Also checks every half hour that it's still running, whenever the phone is awake. */
        fun sync(app: NudgeApp) {
            val alarms = app.getSystemService(AlarmManager::class.java); val service = Intent(app, Watcher::class.java)
            val check = PendingIntent.getBroadcast(app, 1, Intent(app, WakeReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            if (app.store.limits().none { it.on }) { app.stopService(service); return alarms.cancel(check) }
            // Android refuses this at some moments in the background. The alarm is one it allows.
            try { app.startForegroundService(service) } catch (e: IllegalStateException) { Log.w("Nudge", "Couldn't start watching yet") }
            alarms.setExact(AlarmManager.RTC, System.currentTimeMillis() + 30 * 60_000, check)
        }
    }
}
