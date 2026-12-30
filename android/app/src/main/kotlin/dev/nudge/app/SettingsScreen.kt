package dev.nudge.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

@Composable
fun SettingsScreen(d: Data, go: Actions) {
    var found by remember { mutableStateOf<Contents?>(null) }
    val files = go.app.contentResolver
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) go.app.scope.launch {
            val message = withContext(Dispatchers.IO) {
                try {
                    val all = go.app.store.all(); val text = Backup.write(all)
                    (files.openOutputStream(uri, "wt") ?: throw IOException()).use { it.write(text.encodeToByteArray()) }
                    // Read it back, so "exported" is only said about a file that would restore.
                    val back = (files.openInputStream(uri) ?: throw IOException()).use { it.readBytes().decodeToString() }
                    if (Backup.read(back) != all) throw IOException()
                    "Exported ${sizeOf(all)}"
                } catch (e: Exception) { "Couldn't export. Try again, or choose another place." }
            }
            go.say(message, null)
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) go.app.scope.launch {
            try { found = withContext(Dispatchers.IO) { Backup.read((files.openInputStream(uri) ?: throw IOException()).use { it.readNBytes(50_000_000).decodeToString() }) } }
            catch (e: BadBackup) { go.say(e.message!!, null) } catch (e: Exception) { go.say("Couldn't open that file. Nothing was changed.", null) }
        }
    }
    Screen("Settings", go) {
        item { Header("Reminders", Modifier.padding(start = 16.dp, top = 16.dp)) }
        item { Toggle("Pause all reminders", "Nothing is changed or lost. Time limits carry on.", d.paused) { on -> go.change({ Reminder.pause(go.app, on) }) } }
        item { Header("Backup", Modifier.padding(start = 16.dp, top = 20.dp)) }
        item { Line("Export", "Save everything to a file. It's the only copy if you lose this phone, so keep it somewhere else. Anyone who has the file can read it.") { export.launch(Backup.fileName()) } }
        item { Line("Import", "Replace everything here with a file you exported") { import.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) } }
    }
    found?.let { c ->
        Ask("Replace everything?", "The backup has ${sizeOf(c)}. Everything in the app now will be gone.", "Replace", "Cancel", { found = null }) {
            found = null; go.change({ it.load(c) }) { go.say("Imported ${sizeOf(c)}", null) }
        }
    }
}
