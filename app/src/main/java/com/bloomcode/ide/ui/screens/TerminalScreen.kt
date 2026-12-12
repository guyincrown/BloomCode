package com.bloomcode.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.runtime.LineKind
import com.bloomcode.ide.runtime.LogBuffer
import com.bloomcode.ide.runtime.TerminalSession
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.BloomShape

@Composable
fun lineColor(k: LineKind): Color = when (k) {
    LineKind.Input -> MaterialTheme.colorScheme.primary
    LineKind.Err -> MaterialTheme.colorScheme.error
    LineKind.Info -> Bloom.colors.muted
    LineKind.Success -> Bloom.colors.success
    LineKind.Out -> MaterialTheme.colorScheme.onSurface
}

/** Shared log list used by the terminal and the bot console. */
@Composable
fun LogView(log: LogBuffer, fontSize: Int, modifier: Modifier = Modifier) {
    val state = rememberLazyListState()
    val count = log.lines.size
    LaunchedEffect(count, log.tail) { if (count > 0) state.scrollToItem(count) }
    SelectionContainer(modifier) {
        LazyColumn(state = state, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
            if (log.truncated) item { Text("… older output was dropped", color = Bloom.colors.muted, fontSize = fontSize.sp) }
            items(log.lines, key = { it.id }) { l ->
                Text(l.text, color = lineColor(l.kind), fontFamily = FontFamily.Monospace, fontSize = fontSize.sp, lineHeight = (fontSize * 1.4f).sp)
            }
            item { Text(log.tail.ifEmpty { " " }, color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace, fontSize = fontSize.sp) }
        }
    }
}

@Composable
fun TerminalScreen(vm: IdeViewModel, bottomInset: Dp, pending: String?, onPendingHandled: () -> Unit) {
    val project = vm.current
    val settings by vm.settings.collectAsState()
    if (project == null) {
        Column(Modifier.fillMaxSize()) {
            BloomTopBar("Terminal")
            EmptyState(Icons.Rounded.Terminal, "No project open", "The terminal runs inside a project folder. Open or create a project first.")
        }
        return
    }
    val term: TerminalSession = remember(project.id) { vm.c.terminal(project) }
    var input by remember(project.id) { mutableStateOf("") }
    var histPos by remember(project.id) { mutableIntStateOf(-1) }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(pending) { if (pending != null) { term.submit(pending); onPendingHandled() } }

    Column(Modifier.fillMaxSize()) {
        BloomTopBar("Terminal", subtitle = term.prompt(), actions = {
            BloomIconButton(Icons.Rounded.ContentCopy, "Copy output", { clipboard.setText(AnnotatedString(term.log.plainText())); vm.toast("Output copied") })
            BloomIconButton(Icons.Rounded.DeleteSweep, "Clear", { term.log.clear() })
        })
        LogView(term.log, settings.terminalFontSize, Modifier.weight(1f).fillMaxWidth().background(Bloom.colors.editorBg))
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = bottomInset + 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BloomIconButton(Icons.Rounded.KeyboardArrowUp, "Previous command", {
                if (term.history.isNotEmpty()) { histPos = (if (histPos < 0) term.history.size - 1 else (histPos - 1).coerceAtLeast(0)); input = term.history[histPos] }
            })
            BloomIconButton(Icons.Rounded.KeyboardArrowDown, "Next command", {
                if (histPos >= 0) { histPos++; if (histPos >= term.history.size) { histPos = -1; input = "" } else input = term.history[histPos] }
            })
            BloomTextField(input, { input = it }, Modifier.weight(1f), placeholder = if (term.running) "Running…" else "command", imeAction = androidx.compose.ui.text.input.ImeAction.Send, monospace = true,
                onImeAction = { if (input.isNotBlank()) { term.submit(input); input = ""; histPos = -1 } })
            if (term.running) BloomIconButton(Icons.Rounded.Stop, "Stop", { term.stop() }, tint = MaterialTheme.colorScheme.error)
            else BloomIconButton(Icons.AutoMirrored.Rounded.Send, "Run", { if (input.isNotBlank()) { term.submit(input); input = ""; histPos = -1 } })
        }
    }
}
