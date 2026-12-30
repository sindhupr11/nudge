package dev.nudge.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

val Repeat.words get() = label(::timeText) { dayName(it) }

/** The tab for one kind. Routines show today's first. */
@Composable
fun Entries(d: Data, t: Type, resumed: Int, go: Actions) = Screen(t.many, go, tab = t.tab, add = "Add ${t.one.lowercase()}" to { go.open("new:${t.name}") }, actions = { TextButton({ go.open("settings") }) { Text("Settings") } }) {
    val mine = d.active.filter { it.type == t }
    reminders(d, mine, resumed, go)
    if (mine.isEmpty()) item { Hint(if (t == Type.ROUTINE) "Things you do regularly, such as skincare at night. Tick them off each day. On days with a reminder, they can also come up after too long on an app." else "Things to do instead of scrolling, such as calling a friend. Up to two come up after too long on an app.") }
    val (today, later) = mine.partition { !t.daily || it.isFor(d.today) }
    if (t.daily && today.isNotEmpty()) {
        val n = today.count { it.id in d.done }
        item(key = "today") {
            Column(Modifier.animateItem().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) { Header("Today"); Text("$n of ${today.size} done", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                LinearProgressIndicator({ n.toFloat() / today.size }, Modifier.fillMaxWidth().height(6.dp), color = MaterialTheme.colorScheme.tertiary, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, gapSize = 0.dp, drawStopIndicator = {})
            }
        }
    } else item { Spacer(Modifier.height(8.dp)) }
    items(today, key = { it.id }) { Row(d, it, go, Modifier.animateItem()) }
    if (later.isNotEmpty()) item(key = "later") { Header("Not today", Modifier.animateItem().padding(start = 16.dp, top = 20.dp, bottom = 4.dp)) }
    items(later, key = { it.id }) { Row(d, it, go, Modifier.animateItem()) }
    old(d, t, go)
}

/** Says so if the reminders here can't show. */
private fun LazyListScope.reminders(d: Data, some: List<Entry>, resumed: Int, go: Actions) {
    if (d.paused) item { Notice("Reminders are paused", "Start them again") { go.change({ Reminder.pause(go.app, false) }) } }
    else if (some.any { it.repeat != null }) item { NotificationAccess(resumed) }
}
private fun LazyListScope.old(d: Data, t: Type, go: Actions) {
    val n = d.old.count { it.type == t }
    if (n > 0) item(key = "old") { TextButton({ go.open("old:${t.name}") }, Modifier.animateItem().padding(horizontal = 4.dp, vertical = 8.dp)) { Text("Archived ($n)") } }
}

@Composable
private fun Row(d: Data, e: Entry, go: Actions, modifier: Modifier) {
    val box = e.status == Status.ACTIVE && e.type.daily && e.isFor(d.today); val done = box && e.id in d.done
    Tile(modifier, quiet = done) {
        Row(Modifier.fillMaxWidth().clickable { go.open("entry:${e.id}") }.padding(start = if (box) 4.dp else 16.dp, end = 16.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (box) Checkbox(done, { tick(d, e, it, go) }, Modifier.semantics { contentDescription = "${e.text}, done today" })
            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                Text(e.text, style = MaterialTheme.typography.bodyLarge, textDecoration = if (done) TextDecoration.LineThrough else null, color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                val under = if (e.status != Status.ACTIVE) e.status.name.lowercase().replaceFirstChar(Char::uppercase) else e.repeat?.words.orEmpty()
                if (under.isNotEmpty()) Text(under, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun tick(d: Data, e: Entry, done: Boolean, go: Actions) = go.change({ it.tick(e.id, d.today, done); if (done) Reminder.clear(go.app, e.id) })

@Composable
fun OldEntries(d: Data, t: Type, go: Actions) = Screen("Archived ${t.many.lowercase()}", go) {
    val mine = d.old.filter { it.type == t }
    item { Spacer(Modifier.height(8.dp)) }
    if (mine.isEmpty()) item { Hint("Nothing here.") }
    items(mine, key = { it.id }) { Row(d, it, go, Modifier.animateItem()) }
}

@Composable
fun EntryScreen(d: Data, e: Entry, go: Actions) {
    fun mark(to: Status, said: String) { go.back(); go.change({ it.mark(e.id, to); Reminder.clear(go.app, e.id) }) { go.say(said) { go.change({ it.mark(e.id, e.status) }) } } }
    val active = e.status == Status.ACTIVE; val done = e.id in d.done
    Screen(e.type.one, go, actions = { TextButton({ go.open("edit:${e.id}") }) { Text("Edit") } }, bottom = {
        if (!active) Button({ mark(Status.ACTIVE, "Back on your list") }) { Text("Put back") }
        else {
            OutlinedButton({ mark(Status.ARCHIVED, "Archived") }) { Text("Archive") }
            if (e.type.daily) { if (done) FilledTonalButton({ tick(d, e, false, go) }) { Text("Not done yet") } else Button({ tick(d, e, true, go) }) { Text("Done today") } }
        }
    }) {
        item {
            Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
                Text(e.text, style = MaterialTheme.typography.headlineSmall)
                if (done && active) Text("Done today", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.titleMedium)
                if (!active) Text(e.status.name.lowercase().replaceFirstChar(Char::uppercase), color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.titleMedium)
                e.note?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                Text(e.repeat?.let { "Reminds you: ${it.words}" } ?: "No reminder", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Added ${dayName(e.added, d.today).let { if (it == "Today" || it == "Yesterday") it.lowercase() else it }}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val KINDS = listOf("Every day", "Some days", "Every few days", "Every few hours", "Once")

@Composable
fun EntryForm(old: Entry?, start: Type, go: Actions) {
    val r = old?.repeat; val soon = remember { LocalDateTime.now().plusHours(1) }
    var type by rememberSaveable { mutableStateOf(start) }; var text by rememberSaveable { mutableStateOf(old?.text.orEmpty()) }; var note by rememberSaveable { mutableStateOf(old?.note.orEmpty()) }
    var remind by rememberSaveable { mutableStateOf(r != null) }
    var how by rememberSaveable { mutableStateOf(when (r?.kind) { null -> KINDS[0]; Kind.DAYS -> if (r.days.size == 7) KINDS[0] else KINDS[1]; Kind.GAP -> KINDS[2]; Kind.HOURS -> KINDS[3]; Kind.ONCE -> KINDS[4] }) }
    var time by rememberSaveable { mutableStateOf(r?.time ?: LocalTime.of(9, 0)) }; var end by rememberSaveable { mutableStateOf(r?.end ?: LocalTime.of(18, 0)) }
    var days by rememberSaveable { mutableIntStateOf(r?.days?.takeIf { it.size < 7 }?.bits ?: 0) }; var every by rememberSaveable { mutableStateOf("${r?.every?.takeIf { r.kind == Kind.GAP || r.kind == Kind.HOURS } ?: 2}") }
    var date by rememberSaveable { mutableStateOf(r?.date ?: soon.toLocalDate()) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }; var dialog by rememberSaveable { mutableStateOf<String?>(null) }; val close = { dialog = null }

    /** What the form says, or null after setting [problem]. */
    fun read(): Entry? {
        fun no(why: String): Entry? { problem = why; return null }
        if (text.isBlank()) return no("Write what it is")
        val n = every.trim().toIntOrNull()
        val repeat = if (!remind) null else when (how) {
            KINDS[0] -> Repeat(Kind.DAYS, time)
            KINDS[1] -> if (days == 0) return no("Pick at least one day") else Repeat(Kind.DAYS, time, days.toDays())
            KINDS[2] -> if (n == null || n !in 1..365) return no("Enter a number of days from 1 to 365") else Repeat(Kind.GAP, time, every = n, date = date)
            KINDS[3] -> if (n == null || n !in 1..23) return no("Enter a number of hours from 1 to 23") else if (end <= time) return no("The end time has to be after the start") else Repeat(Kind.HOURS, time, every = n, end = end)
            else -> if (date.atTime(time) <= LocalDateTime.now() && r != Repeat(Kind.ONCE, time, date = date)) return no("That time has passed") else Repeat(Kind.ONCE, time, date = date)
        }
        return Entry(old?.id ?: 0, type, text.trim(), note.orNull(), old?.status ?: Status.ACTIVE, old?.added ?: LocalDate.now(), repeat)
    }
    val now = listOf(type, text.trim(), note.trim(), remind, if (remind) listOf(how, time, end, days, every, date) else null)
    val before = rememberSaveable { "$now" }
    val leave = { if ("$now" != before) dialog = "leave" else go.back() }
    BackHandler { leave() }
    LaunchedEffect(Unit) { go.snackbar.currentSnackbarData?.dismiss() } // the last "Saved" would cover the switches

    Form(if (old == null) "New ${type.one.lowercase()}" else "Edit", go, leave, problem, actions = { if (old != null) TextButton({ go.back(); go.back(); go.change({ s -> s.delete(old.id).also { Reminder.clear(go.app, old.id) } }) { undo -> go.say("Deleted ${old.text}") { go.change({ undo() }) } } }) { Text("Delete") } },
        buttons = { Button({ read()?.let { e -> go.back(); go.change({ it.put(e) }) { go.say("Saved", null) } } }) { Text("Save") } }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
                if (old != null) Section("What is it?") { Type.entries.forEach { t -> Chip(t.one, type == t) { type = t; problem = null } } }
                OutlinedTextField(text, { text = it; problem = null }, Modifier.fillMaxWidth(), label = { Text(when (type) { Type.ROUTINE -> "Routine, such as Skincare at night"; Type.ACTIVITY -> "Activity, such as Water the plants" }) }, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note (optional)") }, minLines = 2, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
            }
            Toggle("Notify me", null, remind) { remind = it; problem = null }
            if (remind) Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
                Section("How often") { KINDS.forEach { k -> Chip(k, how == k) { how = k; problem = null } } }
                if (how == KINDS[1]) Section("On") { DayOfWeek.entries.forEach { day -> val bit = 1 shl day.ordinal; Chip(day.short, days and bit != 0) { days = days xor bit; problem = null } } }
                if (how == KINDS[2] || how == KINDS[3]) OutlinedTextField(every, { every = it; problem = null }, Modifier.fillMaxWidth(), label = { Text(if (how == KINDS[2]) "Days between" else "Hours between") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (how == KINDS[2] || how == KINDS[4]) OutlinedButton({ dialog = "date" }) { Text((if (how == KINDS[2]) "Starting " else "") + dayName(date).let { if (how == KINDS[2] && it.startsWith("To")) it.lowercase() else it }) }
                    OutlinedButton({ dialog = "time" }) { Text((if (how == KINDS[3]) "From " else "At ") + timeText(time)) }
                    if (how == KINDS[3]) OutlinedButton({ dialog = "end" }) { Text("Until ${timeText(end)}") }
                }
                if (type.daily) Text("Quiet once it's ticked for the day.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    when (dialog) {
        "time" -> PickTime(if (how == KINDS[3]) "From" else "Time", time, close) { time = it; problem = null; close() }
        "end" -> PickTime("Until", end, close) { end = it; problem = null; close() }
        "date" -> PickDate(date, close) { date = it; problem = null; close() }
        "leave" -> Ask("Discard changes?", null, "Discard", "Keep editing", close) { close(); go.back() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickTime(title: String, start: LocalTime, close: () -> Unit, pick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(start.hour, start.minute)
    AlertDialog(close, { TextButton({ pick(LocalTime.of(state.hour, state.minute)) }) { Text("OK") } }, dismissButton = { TextButton(close) { Text("Cancel") } }, title = { Text(title) }, text = { TimeInput(state) })
}

private const val DAY = 86_400_000L

/** Today or later. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickDate(start: LocalDate, close: () -> Unit, pick: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    val state = rememberDatePickerState(start.toEpochDay() * DAY, selectableDates = remember {
        object : SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= today.toEpochDay() * DAY; override fun isSelectableYear(year: Int) = year >= today.year }
    })
    DatePickerDialog(close, { TextButton({ state.selectedDateMillis?.let { pick(LocalDate.ofEpochDay(Math.floorDiv(it, DAY))) } }) { Text("OK") } }, dismissButton = { TextButton(close) { Text("Cancel") } }) { DatePicker(state) }
}

@Composable
fun Notice(title: String, button: String, tap: () -> Unit) = Card(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), colors = CardDefaults.cardColors(Brand.accent, Brand.onAccent)) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) { Text(title, style = MaterialTheme.typography.titleMedium); Button(tap, colors = ButtonDefaults.buttonColors(Brand.onAccent, Brand.accent)) { Text(button) } }
}

/** Shown only while the permission is missing. */
@Composable
fun NotificationAccess(resumed: Int) {
    val context = LocalContext.current; val permission = Manifest.permission.POST_NOTIFICATIONS
    var allowed by remember(resumed) { mutableStateOf(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) }
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; refused = !it }
    if (allowed) return
    if (!refused) Notice("Your reminders can't show yet", "Allow notifications") { ask.launch(permission) }
    else Notice("Your reminders can't show yet", "Open Nudge's settings") { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
}
