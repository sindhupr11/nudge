package dev.nudge.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val app get() = application as NudgeApp
    private val resumed = MutableStateFlow(0)
    /** The screen a notification or the cover page asked for, such as entry:3. */
    private val asked = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)) // the top bar is dark in both themes
        // Not when the screen is only being rebuilt, or reopened from recent apps.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) check(intent)
        setContent { NudgeTheme { Surface(Modifier.fillMaxSize()) { Main(app, resumed.collectAsState().value, asked) } } }
    }
    // Also starts the time limits again if I've just come back from allowing them.
    override fun onResume() { super.onResume(); resumed.value++; app.change({}) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); check(intent) }
    private fun check(intent: Intent) { val id = intent.getLongExtra(Reminder.ENTRY, 0); if (id != 0L) asked.value = "entry:$id" else intent.getStringExtra(TAB)?.let { asked.value = it } }
}

/** Opens Nudge on one of its tabs. */
fun openingTab(context: Context, tab: String): Intent = Intent(context, MainActivity::class.java).setAction("dev.nudge.app.$tab").putExtra(TAB, tab)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
private const val TAB = "tab"

/** What the screens show. Loaded again after every change. */
class Data(all: Contents, val paused: Boolean) {
    val today: LocalDate = LocalDate.now()
    val entries = all.entries; val limits = all.limits
    val active = entries.filter { it.status == Status.ACTIVE }; val old = entries.filter { it.status != Status.ACTIVE }.reversed()
    val done = all.ticks.filter { it.day == today }.map { it.entry }.toSet()
}

private const val START = "routines"

@Composable
private fun Main(app: NudgeApp, resumed: Int, asked: MutableStateFlow<String?>) {
    val change by app.changes.collectAsState()
    var data by remember { mutableStateOf<Data?>(null) }
    LaunchedEffect(change, resumed) { data = withContext(Dispatchers.IO) { Data(app.store.all(), app.paused) } }

    // The open screens, such as routines/entry:3/edit:3. Each keeps its scroll position and anything typed until it's closed.
    var path by rememberSaveable { mutableStateOf(START) }
    val states = rememberSaveableStateHolder(); val scope = rememberCoroutineScope(); val snackbar = remember { SnackbarHostState() }
    val go = remember {
        Actions(app, snackbar, open = { if (path.substringAfterLast('/') != it) path += "/$it" }, tab = { if ('/' in path) states.removeState(path); path = it },
            back = { if ('/' in path) { states.removeState(path); path = path.substringBeforeLast('/') } }, say = { text, undo ->
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    val result = snackbar.showSnackbar(text, if (undo == null) null else "Undo", duration = if (undo == null) SnackbarDuration.Short else SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) undo?.invoke()
                }
            })
    }
    val d = data ?: return

    val to by asked.collectAsState()
    LaunchedEffect(to) {
        val screen = to ?: return@LaunchedEffect; asked.value = null
        if ("edit:" in path || "new:" in path) return@LaunchedEffect // a half-filled form stays open rather than being lost
        val e = d.entries.firstOrNull { "entry:${it.id}" == screen }; go.tab(e?.type?.tab ?: screen.takeIf { s -> go.tabs.any { it.first == s } } ?: START); if (e != null) go.open(screen)
    }

    BackHandler(path != START) { if ('/' in path) go.back() else path = START }
    states.SaveableStateProvider(path) {
        val screen = path.substringAfterLast('/'); val id = screen.substringAfter(':', "").toLongOrNull(); val entry = d.entries.firstOrNull { it.id == id }
        when (screen.substringBefore(':')) {
            "entry" -> if (entry != null) EntryScreen(d, entry, go) else Gone(go)
            "edit" -> if (entry != null) EntryForm(entry, entry.type, go) else Gone(go)
            "new" -> EntryForm(null, Type.valueOf(screen.substringAfter(':')), go)
            "old" -> OldEntries(d, Type.valueOf(screen.substringAfter(':')), go)
            "limits" -> Limits(d, resumed, go)
            "apps" -> PickApp(d, go)
            "settings" -> SettingsScreen(d, go)
            else -> Entries(d, Type.entries.firstOrNull { it.tab == screen } ?: Type.ROUTINE, resumed, go)
        }
    }
}

/** What this screen shows was deleted, or is about to load. */
@Composable
private fun Gone(go: Actions) = LaunchedEffect(Unit) { delay(1_000); go.back() }
