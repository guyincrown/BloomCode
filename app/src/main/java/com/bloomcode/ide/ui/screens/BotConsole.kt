package com.bloomcode.ide.ui.screens

import androidx.compose.foundation.text.selection.SelectionContainer
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.bots.BotManager
import com.bloomcode.ide.bots.BotManager.St
import com.bloomcode.ide.ui.components.BloomIconButton
import com.bloomcode.ide.ui.components.BloomTextField
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Locale

private fun tone(s: String): Color {
    val l = s.lowercase()
    return when {
        s.startsWith("▶") -> Color(0xFF4ADE80)
        s.startsWith("■") || l.startsWith("restarting") -> Color(0xFF9AA0AA)
        s.startsWith(">") -> Color(0xFF60A5FA)
        Regex("error|exception|traceback|fatal|failed|econn|enoent").containsMatchIn(l) -> Color(0xFFF87171)
        l.contains("warn") -> Color(0xFFFBBF24)
        else -> Color(0xFFD7DAE0)
    }
}

@Composable
fun BotConsole(id: String, lines: List<BotManager.Line>, st: St) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val ls = rememberLazyListState(); val hs = rememberScrollState()
    var follow by remember { mutableStateOf(true) }
    var wrap by remember { mutableStateOf(true) }
    var stamps by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var size by remember { mutableStateOf(12f) }
    var input by remember { mutableStateOf("") }
    var hist by remember { mutableStateOf(0) }
    val sent = remember { mutableStateListOf<String>() }
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    val shown = if (searching && query.isNotBlank()) lines.filter { it.s.contains(query, true) } else lines
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(1000); value = System.currentTimeMillis() } }
    val dragged by ls.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(shown.size, follow) { if (follow && shown.isNotEmpty()) ls.scrollToItem(shown.lastIndex) }
    LaunchedEffect(dragged, ls.canScrollForward) { if (dragged && ls.canScrollForward) follow = false else if (!ls.canScrollForward) follow = true }
    fun all() = lines.joinToString("\n") { (if (stamps) fmt.format(it.t) + " " else "") + it.s }
    val on = MaterialTheme.colorScheme.primary; val off = MaterialTheme.colorScheme.onSurface

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val up = BotManager.startedAt[id]
        Text(if (st == St.Running && up != null) "Uptime ${(now - up) / 3_600_000}h ${(now - up) / 60_000 % 60}m ${(now - up) / 1000 % 60}s · ${lines.size} lines" else "${lines.size} lines", style = MaterialTheme.typography.labelMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BloomIconButton(Icons.Rounded.ContentCopy, "Copy all", { clip.setText(AnnotatedString(all())) }, size = 36.dp)
            BloomIconButton(Icons.Rounded.Share, "Share logs", { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, all()), "Share logs").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, size = 36.dp)
            BloomIconButton(Icons.Rounded.DeleteSweep, "Clear", { BotManager.clear(id) }, size = 36.dp)
            BloomIconButton(Icons.Rounded.Search, "Search", { searching = !searching; if (!searching) query = "" }, tint = if (searching) on else off, size = 36.dp)
            BloomIconButton(Icons.Rounded.WrapText, "Wrap lines", { wrap = !wrap }, tint = if (wrap) on else off, size = 36.dp)
            BloomIconButton(Icons.Rounded.Schedule, "Timestamps", { stamps = !stamps }, tint = if (stamps) on else off, size = 36.dp)
            BloomIconButton(Icons.Rounded.TextDecrease, "Smaller text", { size = (size - 1f).coerceAtLeast(8f) }, size = 36.dp)
            BloomIconButton(Icons.Rounded.TextIncrease, "Bigger text", { size = (size + 1f).coerceAtMost(20f) }, size = 36.dp)
            BloomIconButton(Icons.Rounded.VerticalAlignBottom, "Auto-scroll", { follow = !follow }, tint = if (follow) on else off, size = 36.dp)
        }
        if (searching) BloomTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = "Filter output")
        Box(Modifier.fillMaxWidth().height(420.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF0B0D10))) {
            SelectionContainer {
            LazyColumn(Modifier.fillMaxSize().padding(10.dp), state = ls) {
                items(shown) { l ->
                    Text((if (stamps) fmt.format(l.t) + "  " else "") + l.s, color = tone(l.s), fontFamily = FontFamily.Monospace, fontSize = size.sp, lineHeight = (size + 4f).sp,
                        softWrap = wrap, modifier = if (wrap) Modifier else Modifier.horizontalScroll(hs))
                }
            }
            }
            if (shown.isEmpty()) Text(if (searching) "No matching lines" else "Console is empty. Press Start.", Modifier.align(Alignment.Center), color = Color(0xFF6B7280))
            if (!follow) BloomIconButton(Icons.Rounded.ArrowDownward, "Jump to latest", { follow = true }, Modifier.align(Alignment.BottomEnd).padding(8.dp), size = 40.dp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BloomTextField(input, { input = it }, Modifier.weight(1f), placeholder = if (st == St.Running) "Type a command…" else "Start the bot to send input")
            BloomIconButton(Icons.Rounded.ArrowUpward, "Previous command", { if (sent.isNotEmpty()) { hist = (hist + 1).coerceAtMost(sent.size); input = sent[sent.size - hist] } }, size = 40.dp)
            BloomIconButton(Icons.Rounded.Send, "Send", {
                if (st == St.Running && input.isNotEmpty()) { BotManager.send(id, input); sent += input; hist = 0; input = ""; follow = true }
            }, enabled = st == St.Running, size = 40.dp)
        }
    }
}
