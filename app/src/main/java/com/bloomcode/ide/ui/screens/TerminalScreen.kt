package com.bloomcode.ide.ui.screens

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.linux.LinuxRuntime
import com.bloomcode.ide.terminal.LineKind
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.editorFontFamily

private val QuickKeys = listOf("/", "-", ".", "|", ">", "&", "~", "$", "\"", "'")

@Composable
fun TerminalScreen(vm: IdeViewModel, bottomInset: Dp, pending: String?, onPendingHandled: () -> Unit) {
    val t = vm.term
    val s by vm.settings.collectAsState()
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var showSaved by remember { mutableStateOf(false) }
    var showEnv by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val linuxBusy by LinuxRuntime.busy.collectAsState()
    val linuxSetup by LinuxRuntime.setup.collectAsState()
    val linuxReady = remember(linuxBusy, linuxSetup) { LinuxRuntime.installed(ctx) }
    val projectId = vm.current?.id
    var savedList by remember(projectId) { mutableStateOf(if (projectId != null) vm.saved.list(projectId) else emptyList()) }
    val runner = rememberTermuxRunner(vm)

    fun runCommand(c: String) { if (t.needsTermux(c)) { t.announceTermux(c); runner.run(c) } else t.submit(c) }

    fun send() {
        val text = input
        input = ""
        t.submit(text)
    }

    // A command started from the editor's Run action: programs Android lacks (node, python...) go straight to Termux.
    LaunchedEffect(pending) {
        if (pending != null) {
            if (t.needsTermux(pending)) { t.announceTermux(pending); runner.run(pending) } else t.submit(pending)
            onPendingHandled()
        }
    }
    LaunchedEffect(t.tick, t.current) {
        val n = t.lines.size + (if (t.current.isNotEmpty()) 1 else 0)
        if (n > 0) listState.scrollToItem(n - 1)
    }

    // The terminal follows Settings > Editor: font family and size change here as soon as they change there.
    val font: FontFamily = remember(s.editorFont, s.customFontPath) { editorFontFamily(s) }
    val size = (s.fontSize - 1).coerceIn(10, 20).sp

    Column(Modifier.fillMaxSize()) {
        BloomTopBar("Terminal", subtitle = t.prompt.removeSuffix(" $"), actions = {
            if (t.running) BloomIconButton(Icons.Rounded.Stop, "Stop", { t.interrupt() })
            BloomIconButton(Icons.Rounded.MoreVert, "More", { menu = true })
        })
        ProjectPicker(vm)

        val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
        val card = RoundedCornerShape(24.dp)
        val panel = if (newUi) Modifier.padding(horizontal = 8.dp, vertical = 4.dp).clip(card).background(Bloom.colors.field).hairline(card) else Modifier
        if (newUi && t.running) com.bloomcode.ide.ui.components.MorphPill(Icons.Rounded.Stop, "Running · tap to stop", Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally)) { t.interrupt() }
        // Long-press the output to select and copy part of it.
        SelectionContainer(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize().then(panel), state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            items(t.lines.size) { i ->
                val l = t.lines[i]
                Text(
                    ansiText(l.text.ifEmpty { " " }), fontFamily = font, fontSize = size, lineHeight = size * 1.35f,
                    color = when (l.kind) {
                        LineKind.Input -> MaterialTheme.colorScheme.primary
                        LineKind.Output -> MaterialTheme.colorScheme.onSurface
                        LineKind.Info -> Bloom.colors.muted
                        LineKind.Error -> MaterialTheme.colorScheme.error
                    },
                )
            }
            if (t.current.isNotEmpty()) item { Text(ansiText(t.current), fontFamily = font, fontSize = size, lineHeight = size * 1.35f) }
        }
        }

        Column(Modifier.fillMaxWidth().then(panel).padding(horizontal = 12.dp).padding(top = 6.dp, bottom = if (newUi) 10.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (linuxBusy || linuxSetup.startsWith("Failed")) Text(linuxSetup, style = MaterialTheme.typography.labelMedium, color = if (linuxBusy) Bloom.colors.muted else MaterialTheme.colorScheme.error, maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (t.linuxSuggestion && !linuxReady && !linuxBusy) BloomChip("Set up Linux for apt-get", false, { LinuxRuntime.install(ctx) }, leading = Icons.Rounded.Download)
            t.termuxSuggestion?.let { cmd ->
                BloomChip("Run in Termux: ${cmd.take(28)}", false, { t.termuxSuggestion = null; runner.run(cmd) }, leading = Icons.Rounded.OpenInNew)
            }
            if (savedList.isNotEmpty() && !t.running) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                savedList.forEach { c -> BloomChip(c.take(24), false, { runCommand(c) }, leading = Icons.Rounded.PlayArrow) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BloomChip("Ctrl+C", false, { t.interrupt() }, leading = Icons.Rounded.Stop)
                BloomChip("Tab", false, { input = t.complete(input) })
                BloomChip("Paste", false, { input += clipboard.getText()?.text.orEmpty() }, leading = Icons.Rounded.ContentPaste)
                BloomChip("Copy all", false, { clipboard.setText(AnnotatedString(t.allText())); vm.toast("Copied") }, leading = Icons.Rounded.ContentCopy)
                BloomChip("Up", false, { t.historyPrev()?.let { input = it } }, leading = Icons.Rounded.ArrowUpward)
                BloomChip("Down", false, { input = t.historyNext() }, leading = Icons.Rounded.ArrowDownward)
                QuickKeys.forEach { k -> BloomChip(k, false, { input += k }) }
            }
            if (!t.running) Text(t.prompt, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BloomTextField(
                    input, { input = it }, Modifier.weight(1f), placeholder = if (t.running) "Send input to the command" else "Command",
                    imeAction = androidx.compose.ui.text.input.ImeAction.Go, onImeAction = ::send, monospace = true, fontFamily = font,
                )
                BloomIconButton(Icons.Rounded.Send, "Run", ::send, size = 48.dp)
            }
        }
        Spacer(Modifier.height(bottomInset))
    }

    if (menu) BloomSheet({ menu = false }) {
        Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            if (LinuxRuntime.supported()) SettingsRow(Icons.Rounded.Dns, "Linux with apt-get", if (linuxReady) "Ready. Commands run in Debian" else "Downloads Debian, Node.js and Python (a few hundred MB)", onClick = {
                menu = false
                if (linuxReady) vm.toast("Already set up. Type apt-get update") else LinuxRuntime.install(ctx)
            })
            SettingsRow(Icons.Rounded.Key, "Environment variables", "Choose the env file, then add, edit or delete variables", onClick = { menu = false; showEnv = projectId != null; if (projectId == null) vm.toast("Open a project first") })
            SettingsRow(Icons.Rounded.DeleteSweep, "Clear", "Empties the screen. Command history is kept", onClick = { menu = false; t.clear() })
            SettingsRow(Icons.Rounded.ContentCopy, "Copy output", "Copies everything shown on the screen", onClick = { menu = false; clipboard.setText(AnnotatedString(t.allText())); vm.toast("Copied") })
            SettingsRow(Icons.Rounded.History, "Clear command history", "Forgets the commands the Up and Down keys recall", onClick = { menu = false; t.clearHistory(); vm.toast("History cleared") })
            SettingsRow(Icons.Rounded.PushPin, "Save this command", "Pins the typed command (or the last one) as a one-tap chip for this project", onClick = {
                menu = false
                val cmd = input.trim().ifEmpty { t.history.lastOrNull().orEmpty() }
                if (projectId == null) vm.toast("Open a project first") else if (cmd.isEmpty()) vm.toast("Type a command first") else { savedList = vm.saved.add(projectId, cmd); vm.toast("Saved") }
            })
            SettingsRow(Icons.Rounded.Bookmarks, "Saved commands", "${savedList.size} pinned for this project. Tap to remove one", onClick = { menu = false; showSaved = true })
            SettingsRow(Icons.Rounded.OpenInNew, "Run in Termux", "Runs the typed command, or the last one, in a Termux session inside a copy of this project", onClick = {
                menu = false
                val cmd = input.trim().ifEmpty { t.history.lastOrNull().orEmpty() }
                if (cmd.isEmpty()) vm.toast("Type a command first") else runner.run(cmd)
            })
            SettingsRow(Icons.Rounded.Info, "Termux status", "Shows what is installed, allowed or missing, and fixes the next step", onClick = { menu = false; runner.showStatus() })
            SwitchRow(Icons.Rounded.Bolt, "Keep Termux awake", "Holds a wake lock while a command runs, so a bot is not paused with the screen off. Also allow Termux to run unrestricted in battery settings", runner.keepAwake, { runner.updateKeepAwake(it) })
            SettingsRow(Icons.Rounded.Sync, "Bring back changes from Termux", "Copies files the last Termux command changed (not .env or keys) into this project", onClick = { menu = false; runner.syncBack() })
            SettingsRow(Icons.Rounded.Download, "Termux setup command", "Copy, then paste it in Termux once. Allows BloomCode to send commands and installs Node.js, Python, Git and nano", onClick = { menu = false; runner.copySetup() })
            SettingsRow(Icons.Rounded.Terminal, "Open Termux", "Switch to the Termux app", onClick = { menu = false; runner.openTermux() })
            SettingsRow(Icons.Rounded.CloudDownload, "Get Termux", "Install it from F-Droid or GitHub (the Google Play version does not work)", onClick = { menu = false; runner.getTermux() })
        }
    }

    val envRoot = vm.files?.root
    if (showEnv && projectId != null && envRoot != null) BloomSheet({ showEnv = false }) {
        Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            EnvPanel(projectId, envRoot)
        }
    }

    if (showSaved) BloomSheet({ showSaved = false }) {
        Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            if (savedList.isEmpty()) Text("Nothing pinned yet. Type a command, then menu > Save this command.", Modifier.padding(16.dp), color = Bloom.colors.muted)
            savedList.forEach { c ->
                SettingsRow(Icons.Rounded.Delete, c, "Tap to remove", onClick = { if (projectId != null) savedList = vm.saved.remove(projectId, c) }, destructive = true)
            }
        }
    }
}
