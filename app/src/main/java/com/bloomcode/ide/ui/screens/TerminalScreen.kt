package com.bloomcode.ide.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.terminal.LineKind
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.editorFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val QuickKeys = listOf("/", "-", ".", "|", ">", "&", "~", "$", "\"", "'")

@Composable
fun TerminalScreen(vm: IdeViewModel, bottomInset: Dp, pending: String?, onPendingHandled: () -> Unit) {
    val t = vm.term
    val s by vm.settings.collectAsState()
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }

    val askRun = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        vm.toast(if (ok) "Allowed. Run it again." else "Allow it in App info > Permissions > Additional permissions")
    }
    val askWrite = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun openLink(intent: Intent) {
        try { ctx.startActivity(intent) } catch (e: Exception) { vm.toast("Could not open that screen") }
    }

    fun termux(command: String) {
        val p = vm.current ?: return vm.toast("Open a project first")
        if (ctx.packageManager.getLaunchIntentForPackage(TERMUX) == null) return vm.toast("Termux is not installed")
        if (ctx.checkSelfPermission(TERMUX_RUN_PERMISSION) != PackageManager.PERMISSION_GRANTED) return askRun.launch(TERMUX_RUN_PERMISSION)
        if (!hasStorage(ctx)) {
            if (Build.VERSION.SDK_INT >= 30) openLink(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            else askWrite.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        scope.launch {
            try {
                vm.saveAllBlocking()
                val dir = withContext(Dispatchers.IO) { exportForTermux(vm.c.projects.dir(p), p.id) }
                val work = "\"\$HOME/bloomcode/${p.id}\""
                sendToTermux(ctx, "mkdir -p $work && cp -rf \"${dir.path}/.\" $work/ && cd $work && { $command\n}; echo; exec bash")
            } catch (e: Exception) { vm.toast(e.message ?: "Could not start Termux") }
        }
    }

    fun send() {
        val text = input
        input = ""
        t.submit(text)
    }

    LaunchedEffect(pending) { if (pending != null) { t.submit(pending); onPendingHandled() } }
    LaunchedEffect(t.lines.size, t.current) {
        val n = t.lines.size + (if (t.current.isNotEmpty()) 1 else 0)
        if (n > 0) listState.scrollToItem(n - 1)
    }

    val font = editorFontFamily(s)
    val size = (s.fontSize - 1).coerceIn(10, 20).sp

    Column(Modifier.fillMaxSize()) {
        BloomTopBar("Terminal", subtitle = t.prompt.removeSuffix(" $"), actions = {
            if (t.running) BloomIconButton(Icons.Rounded.Stop, "Stop", { t.interrupt() })
            BloomIconButton(Icons.Rounded.MoreVert, "More", { menu = true })
        })

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            items(t.lines.size) { i ->
                val l = t.lines[i]
                Text(
                    l.text.ifEmpty { " " }, fontFamily = font, fontSize = size, lineHeight = size * 1.35f,
                    color = when (l.kind) {
                        LineKind.Input -> MaterialTheme.colorScheme.primary
                        LineKind.Output -> MaterialTheme.colorScheme.onSurface
                        LineKind.Info -> Bloom.colors.muted
                        LineKind.Error -> MaterialTheme.colorScheme.error
                    },
                )
            }
            if (t.current.isNotEmpty()) item { Text(t.current, fontFamily = font, fontSize = size, lineHeight = size * 1.35f) }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            t.termuxSuggestion?.let { cmd ->
                BloomChip("Run in Termux: ${cmd.take(28)}", false, { t.termuxSuggestion = null; termux(cmd) }, leading = Icons.Rounded.OpenInNew)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BloomChip("Ctrl+C", false, { t.interrupt() }, leading = Icons.Rounded.Stop)
                BloomChip("Up", false, { t.historyPrev()?.let { input = it } }, leading = Icons.Rounded.ArrowUpward)
                BloomChip("Down", false, { input = t.historyNext() }, leading = Icons.Rounded.ArrowDownward)
                QuickKeys.forEach { k -> BloomChip(k, false, { input += k }) }
            }
            if (!t.running) Text(t.prompt, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BloomTextField(
                    input, { input = it }, Modifier.weight(1f), placeholder = if (t.running) "Send input to the command" else "Command",
                    imeAction = androidx.compose.ui.text.input.ImeAction.Go, onImeAction = ::send, monospace = true,
                )
                BloomIconButton(Icons.Rounded.Send, "Run", ::send, size = 48.dp)
            }
        }
        Spacer(Modifier.height(bottomInset))
    }

    if (menu) BloomSheet({ menu = false }) {
        Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            SettingsRow(Icons.Rounded.DeleteSweep, "Clear", null, onClick = { menu = false; t.clear() })
            SettingsRow(Icons.Rounded.ContentCopy, "Copy output", null, onClick = { menu = false; clipboard.setText(AnnotatedString(t.allText())); vm.toast("Copied") })
            SettingsRow(Icons.Rounded.OpenInNew, "Run in Termux", "Sends the typed command, or the last one", onClick = {
                menu = false
                val cmd = input.trim().ifEmpty { t.history.lastOrNull().orEmpty() }
                if (cmd.isEmpty()) vm.toast("Type a command first") else termux(cmd)
            })
            SettingsRow(Icons.Rounded.Download, "Termux setup command", "Copy, then paste it in Termux once", onClick = { menu = false; clipboard.setText(AnnotatedString(TERMUX_SETUP)); vm.toast("Copied") })
            SettingsRow(Icons.Rounded.CloudDownload, "Get Termux", "F-Droid", onClick = { menu = false; openLink(Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/"))) })
        }
    }
}
