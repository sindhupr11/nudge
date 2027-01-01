package dev.nudge.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun Limits(d: Data, resumed: Int, go: Actions) {
    val context = LocalContext.current; val allowed = remember(resumed) { Screentime.allowed(context) }
    var used by remember { mutableStateOf<Map<String, Triple<Long, Long, Long>>>(emptyMap()) }; var editing by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(d, allowed) { val time = Screentime(context); while (allowed) { used = withContext(Dispatchers.IO) { val at = System.currentTimeMillis(); time.now(at).let { u -> d.limits.associate { it.app to Triple(u.sitting(it.app, at), u.total(it.app, at), u.sinceNudge(it.app, at)) } } }; delay(10_000) } }

    Screen("Limits", go, tab = "limits", add = "Add app" to { go.open("apps") }, actions = { TextButton({ go.open("settings") }) { Text("Settings") } }) {
        if (d.limits.any { it.on }) item { Setup(resumed, d.limits.any { it.on && it.app == INSTAGRAM }) }
        if (d.limits.isEmpty()) item { Hint("No limits. Add an app to be nudged when you've been on it for too long.") } else item { Hint("After this long at a time, Nudge suggests some of today's routines and your activities. You can close that and carry on, and it comes back after the same time again. A break of 5 minutes starts the count from zero.") }
        items(d.limits, key = { it.app }) { l ->
            val time = used[l.app]
            Tile(Modifier.animateItem()) {
                Column(Modifier.clickable(onClickLabel = "Change") { editing = l.app }.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(l.name, style = MaterialTheme.typography.titleMedium); Text("${spent(l.minutes * 60_000L)} at a time", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Switch(l.on, { on -> go.change({ it.put(l.copy(on = on)) }) }, Modifier.semantics { contentDescription = "Limit ${l.name}" })
                    }
                    if (time != null) { val (now, today, sinceNudge) = time
                        LinearProgressIndicator({ (sinceNudge / (l.minutes * 60_000f)).coerceAtMost(1f) }, Modifier.fillMaxWidth().height(8.dp), color = MaterialTheme.colorScheme.tertiary, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, gapSize = 0.dp, drawStopIndicator = {})
                        Text("${spent(now)} this time · ${spent(today)} today", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
    d.limits.firstOrNull { it.app == editing }?.let { l -> LimitDialog(l, { editing = null }, { editing = null; go.change({ it.deleteLimit(l) }) { undo -> go.say("Removed ${l.name}") { go.change({ undo() }) } } }) { n -> editing = null; go.change({ it.put(l.copy(minutes = n)) }) } }
}

@Composable
private fun LimitDialog(l: Limit, close: () -> Unit, remove: () -> Unit, save: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf("${l.minutes}") }; val n = text.trim().toIntOrNull()?.takeIf { it in 1..1440 }
    AlertDialog(close, { TextButton({ save(n!!) }, enabled = n != null) { Text("Save") } }, dismissButton = { Row { TextButton(remove) { Text("Remove") }; TextButton(close) { Text("Cancel") } } }, title = { Text(l.name) }, text = {
        OutlinedTextField(text, { text = it }, label = { Text("Minutes at a time") }, singleLine = true, isError = n == null, supportingText = if (n == null) { { Text("Enter a number from 1 to 1440") } } else null, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
    })
}

/** What still has to be turned on, one step at a time. Shows nothing once it's all done. */
@SuppressLint("BatteryLife") // checking for a limit in the background is what the app is for
@Composable
private fun Setup(resumed: Int, instagram: Boolean) {
    val context = LocalContext.current; val self = Uri.fromParts("package", context.packageName, null)
    val step = remember(resumed, instagram) {
        if (!Screentime.allowed(context)) Triple("Let Nudge see how long apps are open", "Limits don't work without it. Find Nudge in the list and turn it on.", listOf(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, self), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)))
        else if (!Settings.canDrawOverlays(context)) Triple("Let Nudge cover other apps", "Limits don't work without it. Turn on \"Display over other apps\" for Nudge.", listOf(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, self)))
        else if (!context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)) Triple("Let Nudge keep running", "Otherwise Android may stop it to save battery, and the limits with it.", listOf(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, self)))
        else if (instagram && !ReelService.on(context)) Triple("Let Nudge count reels", "Limits work without it. Find Nudge under Accessibility and turn it on. It's only told when something scrolls in Instagram, not what's on your screen.", listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
        else null
    } ?: return
    Card(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), colors = CardDefaults.cardColors(Brand.accent, Brand.onAccent)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Text(step.first, style = MaterialTheme.typography.titleMedium); Text(step.second)
            Button({ step.third.any { runCatching { context.startActivity(it) }.isSuccess } }, colors = ButtonDefaults.buttonColors(Brand.onAccent, Brand.accent)) { Text("Turn on") }
        }
    }
}

/** Every app with an icon, apart from the ones it would be a bad idea to cover. */
private fun apps(c: Context): List<Pair<String, String>> {
    val pm = c.packageManager; fun of(i: Intent) = pm.queryIntentActivities(i, 0).map { it.activityInfo.packageName }
    val leave = of(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)) + of(Intent(Settings.ACTION_SETTINGS)) + listOfNotNull(c.packageName, c.getSystemService(TelecomManager::class.java)?.defaultDialerPackage)
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).filter { it.activityInfo.packageName !in leave }
        .distinctBy { it.activityInfo.packageName }.map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.filter { it.second.isNotBlank() }.sortedBy { it.second.lowercase() }
}

@Composable
fun PickApp(d: Data, go: Actions) {
    val context = LocalContext.current; var all by remember { mutableStateOf<List<Pair<String, String>>?>(null) }; var picked by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { all = withContext(Dispatchers.IO) { apps(context) } }
    val left = all?.filter { (app, _) -> d.limits.none { it.app == app } }
    Screen("Add app", go) {
        item { Spacer(Modifier.height(8.dp)) }
        if (left?.isEmpty() == true) item { Hint("Every app already has a limit.") }
        items(left.orEmpty(), key = { it.first }) { (app, name) -> Text(name, Modifier.fillMaxWidth().clickable { picked = app }.padding(16.dp), style = MaterialTheme.typography.bodyLarge) }
    }
    left?.firstOrNull { it.first == picked }?.let { (app, name) -> NumberDialog(name, "Minutes at a time", 30, 1..1440, { picked = null }) { n -> picked = null; go.back(); go.change({ it.put(Limit(app, name, n)) }) { go.say("$name is limited to ${spent(n * 60_000L)} at a time", null) } } }
}
