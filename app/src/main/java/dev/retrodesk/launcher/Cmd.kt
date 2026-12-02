package dev.retrodesk.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Runs one shell command and returns what it printed (stdout and stderr together, capped, with a time limit).
 * Under Shizuku this runs as the shell user; DisplayService calls it from its own process.
 */
fun runShell(command: String): String = runCatching {
    val p = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
    val out = StringBuilder()
    val reader = Thread {
        runCatching {
            p.inputStream.bufferedReader().use { r ->
                val buf = CharArray(4096)
                while (true) { val n = r.read(buf); if (n < 0) break; synchronized(out) { if (out.length < 65536) out.append(buf, 0, n) } }
            }
        }
    }
    reader.start()
    if (!p.waitFor(20, TimeUnit.SECONDS)) { p.destroyForcibly(); synchronized(out) { out.append("\n[stopped after 20 seconds]") } }
    reader.join(500)
    synchronized(out) { out.toString() }
}.getOrElse { "error: ${it.message}" }

/** One Command Prompt window's text, folder and command history; kept so it survives minimising. */
class CmdSession(start: String) {
    val lines = mutableStateListOf<String>()
    var cwd by mutableStateOf(start)
    val history = mutableListOf<String>()
    var recall = -1
}

private const val CWD_MARK = "__RETRODESK_CWD__"

/** DOS command names mapped to their Android shell equivalents. */
private val DOS = mapOf(
    "dir" to "ls -la", "type" to "cat", "copy" to "cp -r", "move" to "mv", "del" to "rm", "md" to "mkdir", "rd" to "rmdir",
    "ren" to "mv", "ver" to "uname -a", "ipconfig" to "ip addr", "tasklist" to "ps -A", "taskkill" to "kill",
    "where" to "which", "date" to "date", "more" to "cat", "find" to "grep", "cls" to "",
)

@Composable
fun CommandPrompt(s: LauncherState, w: Win) {
    val k = s.skin
    val ses = remember(w.id) { s.cmdSessions.getOrPut(w.id) { CmdSession(android.os.Environment.getExternalStorageDirectory().path).also { it.lines.addAll(banner()) } } }
    val scope = rememberCoroutineScope()
    var tv by remember { mutableStateOf(TextFieldValue("")) }
    var busy by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(ses.lines.size) { if (ses.lines.isNotEmpty()) list.scrollToItem(ses.lines.lastIndex) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun run() {
        val text = tv.text.trim()
        tv = TextFieldValue("")
        ses.lines.add(dosPath(ses.cwd) + ">" + text)
        if (text.isEmpty()) return
        ses.history.add(text); ses.recall = -1
        val first = text.substringBefore(' ').lowercase()
        when (first) {
            "cls" -> { ses.lines.clear(); return }
            "exit" -> { s.close(w); return }
            "help" -> { ses.lines.addAll(helpText()); return }
        }
        val rest = text.substringAfter(' ', "")
        val cmd = DOS[first]?.let { if (rest.isEmpty()) it else "$it $rest" } ?: text
        busy = true
        scope.launch {
            val svc = ShizukuBridge.service
            val script = "cd '${ses.cwd.replace("'", "'\\''")}' 2>/dev/null; $cmd\necho; echo $CWD_MARK\$(pwd)"
            val raw = withContext(Dispatchers.IO) {
                if (svc != null) runCatching { svc.exec(script) }.getOrElse { "error: ${it.message}" } else runShell(script)
            }
            val at = raw.lastIndexOf(CWD_MARK)
            val body = if (at >= 0) raw.substring(0, at).trimEnd('\n') else raw.trimEnd('\n')
            if (at >= 0) raw.substring(at + CWD_MARK.length).trim().takeIf { File(it).isDirectory }?.let { ses.cwd = it }
            if (body.isNotBlank()) ses.lines.addAll(body.lines())
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().padding(4.dp).background(Pal.mediaScreen).padding(4.dp)) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list) {
            items(ses.lines.size) { i ->
                T(ses.lines[i].ifEmpty { " " }, color = Pal.mediaScreenText, size = 12.sp, family = FontFamily.Monospace)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            T(dosPath(ses.cwd) + ">", color = Pal.mediaScreenText, size = 12.sp, family = FontFamily.Monospace, maxLines = 1)
            BasicTextField(
                tv, { tv = it }, Modifier.weight(1f).focusRequester(focus).padding(start = 4.dp),
                enabled = !busy, singleLine = true,
                textStyle = TextStyle(fontSize = 12.sp, color = Pal.mediaScreenText, fontFamily = FontFamily.Monospace),
                cursorBrush = SolidColor(Pal.mediaScreenText),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { run() }),
            )
            // Recall the previous command.
            Pressable(onClick = {
                if (ses.history.isNotEmpty()) {
                    ses.recall = if (ses.recall < 0) ses.history.lastIndex else maxOf(0, ses.recall - 1)
                    val h = ses.history[ses.recall]; tv = TextFieldValue(h, TextRange(h.length))
                }
            }) { Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { T("▲", color = Pal.mediaScreenText, size = 12.sp) } }
        }
    }
}

internal fun banner(): List<String> = listOf(
    "RetroDesk [Version " + "1.3" + "]",
    if (ShizukuBridge.service != null) "Commands run as the shell user (Shizuku)." else "Shizuku is off: commands run with RetroDesk's own access.",
    "Type HELP for commands.", "",
)

private fun helpText(): List<String> = listOf(
    "CLS     clear the screen", "EXIT    close this window", "CD      change folder (cd .., cd /sdcard)",
    "DIR TYPE COPY MOVE DEL MD RD REN  work like their DOS names",
    "Anything else runs as an Android shell command (ls, pm, am, settings, getprop...).", "",
)

/** Start → Run: a program, folder or web address typed by name. */
@Composable
fun RunDialog(s: LauncherState, w: Win) {
    val k = s.skin
    var tv by remember { mutableStateOf(TextFieldValue("")) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun ok() {
        val err = s.runText(tv.text)
        if (err == null) s.close(w) else error = err
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(Glyphs.run, null, Modifier.size(32.dp))
            T("Type the name of a program, folder or web address.", Modifier.weight(1f), size = 13.sp)
        }
        BasicTextField(
            tv, { tv = it; error = null }, Modifier.fillMaxWidth().height(36.dp).field(k).padding(horizontal = 6.dp, vertical = 8.dp).focusRequester(focus),
            singleLine = true,
            textStyle = TextStyle(fontSize = 15.sp, color = Pal.text), cursorBrush = SolidColor(Pal.text),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onGo = { ok() }),
        )
        error?.let { T(it, color = Pal.danger, size = 12.sp) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            SkinButton(k, "OK") { ok() }
            SkinButton(k, "Cancel") { s.close(w) }
        }
    }
}
