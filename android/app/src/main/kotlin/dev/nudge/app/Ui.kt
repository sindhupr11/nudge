package dev.nudge.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** What every screen can do. */
class Actions(val app: NudgeApp, val snackbar: SnackbarHostState, val open: (String) -> Unit, val tab: (String) -> Unit, val back: () -> Unit, val say: (String, (() -> Unit)?) -> Unit) {
    /** The path and name of each tab. */
    val tabs = Type.entries.map { it.tab to it.many } + ("limits" to "Limits")
    /** For taps with no form to keep. Says so if it didn't work. */
    fun <T> change(write: (Store) -> T, then: (T) -> Unit = {}) = app.change(write, { say("Couldn't save that. Nothing was changed.", null) }, then)
}

/** A scrolling list with a title. [top] stays in place above it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen(title: String, go: Actions, tab: String? = null, add: Pair<String, () -> Unit>? = null, bottom: (@Composable RowScope.() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, top: @Composable ColumnScope.() -> Unit = {}, content: LazyListScope.() -> Unit) = Scaffold(
    topBar = { Bar(title, go.back.takeIf { tab == null }, actions) },
    floatingActionButton = { if (add != null) AddButton(add.first, add.second) },
    bottomBar = {
        if (tab != null) Tabs(tab, go)
        else if (bottom != null) Surface(tonalElevation = 3.dp) { Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp, Alignment.End), content = bottom) }
    },
    snackbarHost = { SnackbarHost(go.snackbar) },
) { pad ->
    Column(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
        top()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = pad.calculateBottomPadding() + if (add != null) 88.dp else 16.dp), content = content)
    }
}

/** Words are clearer than icons, and take less room. */
@Composable
private fun Tabs(now: String, go: Actions) = Surface(tonalElevation = 3.dp) {
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp)) {
        go.tabs.forEach { (path, name) ->
            val m = Modifier.weight(1f).semantics { selected(now == path) }
            val tight = PaddingValues(horizontal = 4.dp) // so they fit side by side
            if (now == path) FilledTonalButton({}, m, contentPadding = tight) { Text(name, maxLines = 1) } else TextButton({ go.tab(path) }, m, contentPadding = tight) { Text(name, maxLines = 1) }
        }
    }
}
private fun androidx.compose.ui.semantics.SemanticsPropertyReceiver.selected(on: Boolean) { this[androidx.compose.ui.semantics.SemanticsProperties.Selected] = on }

@Composable
fun BackButton(back: () -> Unit) = IconButton(back) { Icon(painterResource(R.drawable.back), "Back") }

@Composable
fun Hint(text: String) = Text(text, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Header(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

/** Choices that wrap onto more lines. */
@Composable
fun Section(title: String, content: @Composable FlowRowScope.() -> Unit) = Column {
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
fun Chip(text: String, selected: Boolean, tap: () -> Unit) = FilterChip(selected, tap, { Text(text) })

/** A form that scrolls, with its buttons always in reach above the keyboard. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Form(title: String, go: Actions, back: () -> Unit, problem: String?, actions: @Composable RowScope.() -> Unit = {}, buttons: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) = Scaffold(
    Modifier.imePadding(),
    topBar = { Bar(title, back, actions) },
    bottomBar = {
        Surface(tonalElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                problem?.let { Text(it, Modifier.padding(bottom = 4.dp), color = MaterialTheme.colorScheme.error) }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End), content = buttons)
            }
        }
    },
    snackbarHost = { SnackbarHost(go.snackbar) },
) { pad -> Column(Modifier.padding(pad), content = content) }

@Composable
fun Ask(title: String, text: String?, yes: String, no: String, cancel: () -> Unit, confirm: () -> Unit) = AlertDialog(cancel,
    { TextButton(confirm) { Text(yes) } }, dismissButton = { TextButton(cancel) { Text(no) } }, title = { Text(title) }, text = text?.let { { Text(it) } })

/** Null when the box was left empty. */
fun String.orNull() = trim().ifEmpty { null }

fun dayName(d: LocalDate, today: LocalDate = LocalDate.now()): String =
    when (d) { today -> "Today"; today.minusDays(1) -> "Yesterday"; today.plusDays(1) -> "Tomorrow"; else -> d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "EEE d MMM" else "d MMM yyyy")) }

fun timeText(t: LocalTime): String = t.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

/** One thing in a list, on its own card. */
@Composable
fun Tile(modifier: Modifier = Modifier, quiet: Boolean = false, content: @Composable () -> Unit) =
    Surface(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), MaterialTheme.shapes.medium, if (quiet) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainer, content = content)

/** A setting: what it is, and what it's set to. */
@Composable
fun Line(title: String, about: String, tap: () -> Unit) = Column(Modifier.fillMaxWidth().clickable(onClick = tap).padding(horizontal = 16.dp, vertical = 12.dp)) {
    Text(title, style = MaterialTheme.typography.bodyLarge); Text(about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Toggle(title: String, about: String?, on: Boolean, change: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyLarge); if (about != null) Text(about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Switch(on, null)
    }

/** A number typed in a dialog. [save] is only given one in [range]. */
@Composable
fun NumberDialog(title: String, label: String, start: Int, range: IntRange, close: () -> Unit, save: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf("$start") }; var wrong by rememberSaveable { mutableStateOf(false) }
    AlertDialog(close, { TextButton({ val n = text.trim().toIntOrNull(); if (n != null && n in range) save(n) else wrong = true }) { Text("Save") } }, dismissButton = { TextButton(close) { Text("Cancel") } }, title = { Text(title) }, text = {
        OutlinedTextField(text, { text = it; wrong = false }, label = { Text(label) }, singleLine = true, isError = wrong, supportingText = if (wrong) { { Text("Enter a number from ${range.first} to ${range.last}") } } else null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    })
}
