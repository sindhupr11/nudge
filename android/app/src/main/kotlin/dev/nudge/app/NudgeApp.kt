package dev.nudge.app

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class NudgeApp : Application() {
    val store by lazy { Store(this) }
    /** Goes up whenever stored data changes, so an open screen can refresh. */
    val changes = MutableStateFlow(0)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val oneAtATime = Dispatchers.IO.limitedParallelism(1)
    private val settings by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    /** Stops every reminder without changing any of them. Time limits carry on. */
    var paused: Boolean
        get() = settings.getBoolean("paused", false)
        set(value) { settings.edit().putBoolean("paused", value).commit() }

    private val nudges by lazy { getSharedPreferences("nudges", MODE_PRIVATE) }
    /** When each app last had Nudge's page over it. Kept so the count is still right if Android restarts the app. */
    fun nudged(app: String, at: Long = System.currentTimeMillis()) { nudges.edit().putLong(app, at).commit() }
    fun nudges(): List<Moment> = nudges.all.map { (app, at) -> Moment(at as Long, Did.NUDGED, app) }
    /** For the tests. */
    fun forgetNudges() { nudges.edit().clear().commit() }

    private val reels by lazy { getSharedPreferences("reels", MODE_PRIVATE) }
    /** How many reels I've seen today. Only today's are kept. */
    fun reels(): Int = if (reels.getString("day", null) == "${LocalDate.now()}") reels.getInt("count", 0) else 0
    fun sawReel() { val n = reels() + 1; reels.edit().putString("day", "${LocalDate.now()}").putInt("count", n).apply() }

    /**
     * Saves in the order things were tapped, and finishes even if the screen closes. Then sets the reminders and the time limits to match.
     * Exactly one of [failed] and [then] runs afterwards, on the main thread.
     */
    fun <T> change(write: (Store) -> T, failed: () -> Unit = {}, then: (T) -> Unit = {}) {
        scope.launch {
            val result = withContext(oneAtATime) { runCatching { write(store).also { Reminder.sync(this@NudgeApp) } } }
            changes.update { it + 1 }
            result.onSuccess(then).onFailure { Log.w("Nudge", "Couldn't save: ${it.javaClass.simpleName}"); failed() } // no details: logs can hold what was typed
        }
    }
}
