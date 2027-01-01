package dev.nudge.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.random.Random

/** What to suggest, different each time: up to two routines that have a reminder today and aren't ticked yet, and up to two activities. */
class Suggestions(val routines: List<Entry>, val activities: List<Entry>)
fun suggestions(c: Contents, today: LocalDate, random: Random = Random): Suggestions {
    val done = c.ticks.filter { it.day == today }.map { it.entry }.toSet(); val active = c.entries.filter { it.status == Status.ACTIVE }.shuffled(random)
    return Suggestions(active.filter { it.type == Type.ROUTINE && it.isDue(today) && it.id !in done }.take(2), active.filter { it.type == Type.ACTIVITY }.take(2))
}

/** Comes up over an app after too long at a time. Closing it goes back to that app, and it comes back after the same time again. */
class CoverActivity : ComponentActivity() {
    private var shown by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        show(intent)
        // Back closes it, which goes back to the app underneath.
        setContent { NudgeTheme { shown?.let { i -> Cover(application as NudgeApp, i.getStringExtra(APP).orEmpty(), i.getStringExtra(NAME).orEmpty(), i.getIntExtra(MINUTES, 0), ::finish, ::home) { startActivity(it); finish() } } } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); show(intent) }
    /** Counts from here, and not from when it was asked for, in case it never came up. */
    private fun show(intent: Intent) { shown = intent; intent.getStringExtra(APP)?.let((application as NudgeApp)::nudged) }
    // Gone as soon as I leave it, so it never shows up on its own later.
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) finish() }
    private fun home() { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish() }

    companion object {
        private const val APP = "app"; private const val NAME = "name"; private const val MINUTES = "minutes"
        /** [minutes] is how long I've been on it this time, which is more than the limit if I've carried on before. */
        fun over(c: Context, l: Limit, minutes: Int): Intent = Intent(c, CoverActivity::class.java).putExtra(APP, l.app).putExtra(NAME, l.name).putExtra(MINUTES, minutes).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}

@Composable
private fun Cover(app: NudgeApp, limited: String, name: String, minutes: Int, close: () -> Unit, home: () -> Unit, open: (Intent) -> Unit) {
    val seed = rememberSaveable { Random.nextInt() }; var ideas by remember { mutableStateOf<Suggestions?>(null) }; var time by remember { mutableLongStateOf(0) }
    LaunchedEffect(limited) { withContext(Dispatchers.IO) { ideas = suggestions(app.store.all(), LocalDate.now(), Random(seed)); val at = System.currentTimeMillis(); time = if (Screentime.allowed(app)) Screentime(app).now(at).total(limited, at) else 0 } }
    Surface(Modifier.fillMaxSize(), color = Brand.bar, contentColor = Brand.onBar) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                Text("That's ${spent(minutes * 60_000L)} of $name", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
                Text("${spent(time)} in total today.", style = MaterialTheme.typography.bodyLarge)
                ideas?.let {
                    Text("How about one of these instead?", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
                    Some(Type.ROUTINE, "Routines for today", it.routines, "None left with a reminder today.", app, open)
                    Some(Type.ACTIVITY, "Activities", it.activities, "None yet. Add some in Nudge, and they'll come up here.", app, open)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(home, Modifier.fillMaxWidth().height(56.dp), colors = ButtonDefaults.buttonColors(Brand.accent, Brand.onAccent)) { Text("Go to home screen", style = MaterialTheme.typography.titleMedium) }
            TextButton(close, Modifier.fillMaxWidth().height(48.dp), colors = ButtonDefaults.textButtonColors(contentColor = Brand.onBar)) { Text("Continue $name", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

/** A few of one kind, and a way to all of them. */
@Composable
private fun Some(type: Type, title: String, some: List<Entry>, none: String, context: Context, open: (Intent) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = Brand.accent)
        TextButton({ open(openingTab(context, type.tab)) }, colors = ButtonDefaults.textButtonColors(contentColor = Brand.accent)) { Text("Open ${type.many.lowercase()}") }
    }
    if (some.isEmpty()) Text(none, style = MaterialTheme.typography.bodyMedium)
    some.forEach { e ->
        Surface({ open(Reminder.opening(context, e.id)) }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Color.White.copy(alpha = 0.10f), contentColor = Brand.onBar) {
            Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(e.text, style = MaterialTheme.typography.titleMedium, maxLines = 3); (e.note ?: e.repeat?.takeIf { type == Type.ROUTINE }?.words)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2) } }
                Text("Do this", color = Brand.accent, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
