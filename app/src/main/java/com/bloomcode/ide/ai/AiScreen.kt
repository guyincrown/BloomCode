package com.bloomcode.ide.ai

import androidx.compose.ui.text.input.PasswordVisualTransformation
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import com.bloomcode.ide.editor.Highlighter
import com.bloomcode.ide.editor.Language
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.LocalIsDark
import com.bloomcode.ide.ui.theme.syntaxColor
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bloomcode.ide.data.ProjectFiles
import com.bloomcode.ide.data.ReadResult
import com.bloomcode.ide.data.SecretStore
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.BloomMascot
import com.bloomcode.ide.ui.components.BloomMood
import com.bloomcode.ide.ui.components.BloomSpot
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Msg(val user: Boolean, val text: String, val edits: Map<String, String> = emptyMap(), val seen: Map<String, String> = emptyMap(), val notes: Map<String, String> = emptyMap())

private val Block = Regex("<<<FILE (.+?)>>>\\r?\\n(.*?)\\r?\\n?<<<END>>>", RegexOption.DOT_MATCHES_ALL)
internal val Secret = Regex("(^|/)(\\.env[^/]*|[^/]*\\.(pem|key|jks|keystore|p12)|id_rsa[^/]*|[^/]*(credential|secret)[^/]*)$", RegexOption.IGNORE_CASE)
internal val Skip = setOf(".git", "node_modules", "build", "dist", ".gradle")
internal const val RULES = "You are the coding assistant inside the BloomCode mobile IDE. Be brief. To create or change a file, output its COMPLETE new content as:\n<<<FILE relative/path>>>\ncontent\n<<<END>>>\nUse paths relative to the project root and never add a new top-level project folder. Only rewrite an existing file if its content was given to you."

internal const val HANDOFF_RULES = RULES + "\nReply in the chat (not in a canvas or attachment). Put each changed file in its own <<<FILE ...>>> block exactly as shown, with the complete file, never with \"rest unchanged\" placeholders, and do not wrap the blocks in markdown code fences."

class AiViewModel(app: Application) : AndroidViewModel(app) {
    var chat by mutableStateOf(listOf<Msg>()); private set
    var models by mutableStateOf(listOf<Pair<String, String>>()); private set
    var model by mutableStateOf<Pair<String, String>?>(null)
    var busy by mutableStateOf(false); private set
    var signingIn by mutableStateOf(false); private set
    var email by mutableStateOf<String?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    var notice by mutableStateOf<String?>(null); private set
    var undo by mutableStateOf<Map<File, String?>?>(null); private set
    private var client: ChatGpt? = null
    private var job: Job? = null
    private var login: Job? = null
    private var project: String? = null

    fun bind(ide: IdeViewModel) {
        if (client == null) client = ChatGpt(getApplication(), ide.c.secrets)
        if (project != ide.current?.id) { job?.cancel(); project = ide.current?.id; chat = emptyList(); undo = null; error = null }
        refresh()
    }

    private fun refresh() {
        email = client?.account()?.optString("email")
        if (email != null && models.isEmpty()) viewModelScope.launch {
            attempt { models = client!!.models(); model = models.firstOrNull() ?: error("No models are available for this account.") }
        }
    }

    private suspend fun attempt(block: suspend () -> Unit) {
        try { error = null; block() }
        catch (e: TimeoutCancellationException) { error = "Sign-in timed out." }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if (e is SignInRequired || e.message == "SIGN_IN") { signOut(); error = "Your session ended. Sign in again." + ((e as? SignInRequired)?.let { " (${it.code}${if (it.detail.isNotBlank()) ": " + it.detail else ""})" } ?: "") } else { error = e.message ?: "Something went wrong." }
        }
    }

    fun signIn() {
        login?.cancel(); signingIn = true
        login = viewModelScope.launch { attempt { client!!.signIn(); refresh() }; signingIn = false }
    }
    fun paste(url: String) = client?.paste(url)
    fun useKey(key: String) {
        login?.cancel()
        login = viewModelScope.launch { attempt { client!!.useApiKey(key.trim()); refresh() } }
    }
    fun signOut() { job?.cancel(); client?.signOut(); email = null; models = emptyList(); model = null; chat = emptyList() }
    fun stop() { job?.cancel() }

    /** Project listing plus file contents (open file and mentioned files first), capped so requests stay small. */
    private fun context(root: File, ask: String, active: String?, budget: Int): Pair<String, Map<String, String>> {
        val all = root.walkTopDown().onEnter { it == root || it.name !in Skip }.filter { it.isFile }
            .map { it.relativeTo(root).path to it }.filter { !Secret.containsMatchIn(it.first) }.take(400).toList()
        val seen = linkedMapOf<String, String>()
        var left = budget
        for ((rel, f) in all.sortedBy { if (it.first == active) 0 else if (ask.contains(it.second.name)) 1 else 2 }) {
            if (f.length() > left) continue
            val r = ProjectFiles.read(f) as? ReadResult.Ok ?: continue
            seen[rel] = r.text; left -= r.text.length
        }
        val text = "Project files:\n" + all.joinToString("\n") { it.first } + "\n\nOpen file: ${active ?: "none"}\n" +
            seen.entries.joinToString("") { "\n<<<FILE ${it.key}>>>\n${it.value}\n<<<END>>>\n" }
        return text to seen
    }

    fun send(ide: IdeViewModel, ask: String) {
        val root = ide.files?.root ?: return
        val slug = model?.first ?: return
        val history = chat
        chat = history + Msg(true, ask)
        busy = true
        job = viewModelScope.launch {
            attempt {
                ide.saveAllBlocking()
                val active = ide.activeFile?.rel
                val base = chat
                var reply = ""
                var seen: Map<String, String> = emptyMap()
                // Past replies carry whole files; keep only their text, capped, so history stays small.
                val past = history.takeLast(6).map { it.user to Block.replace(it.text, "[file omitted]").take(3_000) }
                // If the model's context window is smaller than expected, retry with less project content.
                val budgets = listOf(60_000, 20_000, 6_000, 0)
                for ((i, budget) in budgets.withIndex()) {
                    val (info, s2) = withContext(Dispatchers.IO) { context(root, ask, active, budget) }
                    val input = JSONArray()
                    past.forEach { (user, text) -> input.put(JSONObject().put("role", if (user) "user" else "assistant").put("content", text)) }
                    input.put(JSONObject().put("role", "user").put("content", "$info\n\nRequest: $ask"))
                    try {
                        reply = client!!.respond(slug, RULES, input) { part -> viewModelScope.launch { if (busy && job?.isActive == true) chat = base + Msg(false, part) } }
                        seen = s2; break
                    } catch (e: IllegalStateException) {
                        val m = e.message.orEmpty().lowercase()
                        val tooLong = "context window" in m || "context length" in m || "context_length" in m || "too long" in m
                        if (!tooLong || i == budgets.lastIndex) throw e
                    }
                }
                val edits = Block.findAll(reply).associate { it.groupValues[1].trim() to it.groupValues[2] + "\n" }
                val notes = withContext(Dispatchers.IO) { edits.mapValues { (rel, body) -> ReplyParser.noteFor(root, rel, body) } }
                busy = false
                chat = base + Msg(false, reply, edits, seen, notes)
            }
            busy = false
        }
    }

    /** No API: builds the prompt (rules, project files, request), copies it and opens the ChatGPT app. */
    fun handoff(ide: IdeViewModel, ask: String) {
        val root = ide.files?.root ?: return
        notice = null; error = null
        chat = chat + Msg(true, ask)
        viewModelScope.launch {
            ide.saveAllBlocking()
            val (info, _) = withContext(Dispatchers.IO) { context(root, ask, ide.activeFile?.rel, 30_000) }
            notice = Handoff.launch(getApplication<Application>(), HANDOFF_RULES + "\n\n" + info + "\n\nRequest: " + ask)
        }
    }

    /** Reads ChatGPT's reply (from the clipboard), finds the files in it and lines them up with the project, ready to apply. */
    fun importReply(ide: IdeViewModel, raw: String) {
        val files = ide.files ?: return
        notice = null; error = null
        if (raw.isBlank()) { error = "The clipboard is empty. Copy ChatGPT's reply first, then import."; return }
        viewModelScope.launch {
            ide.saveAllBlocking()
            val r = withContext(Dispatchers.IO) { ReplyParser.parse(raw, files, ide.activeFile?.rel) }
            if (r.edits.isEmpty()) {
                chat = chat + Msg(false, raw.trim())
                error = r.problem ?: "No files found in that reply. Copy ChatGPT's whole answer and try again."
            } else {
                val text = buildString {
                    if (r.prose.isNotBlank()) append(r.prose.trim()).append("\n\n")
                    r.edits.forEach { (rel, body) -> append("<<<FILE ").append(rel).append(">>>\n").append(body).append("<<<END>>>\n") }
                }
                chat = chat + Msg(false, text, r.edits, r.seen, r.notes)
                notice = "Found ${r.edits.size} file${if (r.edits.size == 1) "" else "s"}. Check the notes, then tap Apply." + (r.problem?.let { " $it" } ?: "")
            }
        }
    }

    /** Writes the proposed files into the open project. Refuses anything unsafe or changed since it was read. */
    fun apply(ide: IdeViewModel, m: Msg, only: String? = null) = viewModelScope.launch {
        attempt {
            val files = ide.files ?: return@attempt
            ide.saveAllBlocking()
            val old = withContext(Dispatchers.IO) {
                val picked = if (only == null) m.edits else m.edits.filterKeys { it == only }
                val targets = picked.map { (rel, text) ->
                    val f = File(files.root, rel)
                    check(files.inside(f) && !Secret.containsMatchIn(rel) && rel.split('/').none { it == ".git" || it == ".." }) { "Blocked path: $rel" }
                    val now = if (f.exists()) (ProjectFiles.read(f) as? ReadResult.Ok)?.text ?: error("Cannot edit $rel") else null
                    check(now == null || now == m.seen[rel]) { "$rel changed or was not shared with the AI. Ask again." }
                    Triple(f, now, text)
                }
                targets.forEach { (f, _, text) -> f.parentFile?.mkdirs(); ProjectFiles.write(f, text) }
                targets.associate { it.first to it.second }
            }
            undo = old
            chat = chat.map { if (it === m) it.copy(edits = if (only == null) emptyMap() else it.edits - only) else it }
            ide.reloadFromDisk(old.keys.map { files.rel(it) }); ide.refreshTree()
        }
    }

    fun undoLast(ide: IdeViewModel) = viewModelScope.launch {
        attempt {
            val files = ide.files ?: return@attempt
            val old = undo ?: return@attempt
            ide.saveAllBlocking()
            withContext(Dispatchers.IO) { old.forEach { (f, text) -> if (text == null) f.delete() else ProjectFiles.write(f, text) } }
            undo = null
            ide.reloadFromDisk(old.keys.map { files.rel(it) }); ide.refreshTree()
        }
    }
}

private sealed class Part {
    class Prose(val text: String) : Part()
    /** [edit] = a project file the AI wants to write; otherwise a plain code snippet from the reply. */
    class Code(val path: String, val body: String, val done: Boolean, val edit: Boolean) : Part()
}
private val OpenTag = Regex("<<<FILE (.+?)>>>\\r?\\n")
private val Fence = Regex("```([\\w+#.-]*)[ \\t]*\\r?\\n")
private val FenceAlias = mapOf("kotlin" to "kt", "javascript" to "js", "typescript" to "ts", "python" to "py", "markdown" to "md", "c++" to "cpp", "shell" to "sh", "bash" to "sh")

/** Splits ordinary text into prose and ``` fenced snippets (an unclosed fence is a snippet still streaming). */
private fun fences(text: String, out: MutableList<Part>) {
    var i = 0
    while (true) {
        val m = Fence.find(text, i) ?: break
        if (m.range.first > i) out += Part.Prose(text.substring(i, m.range.first))
        val tag = m.groupValues[1].lowercase()
        val name = "snippet." + (FenceAlias[tag] ?: tag.ifEmpty { "txt" })
        val start = m.range.last + 1
        val end = text.indexOf("```", start)
        if (end < 0) { out += Part.Code(name, text.substring(start), false, false); return }
        out += Part.Code(name, text.substring(start, end).trimEnd(), true, false)
        i = end + 3
    }
    if (i < text.length) out += Part.Prose(text.substring(i))
}

/** Splits a reply into prose, snippets and file blocks (including one that is still streaming). */
private fun parts(text: String): List<Part> {
    val out = mutableListOf<Part>()
    var i = 0
    while (true) {
        val m = OpenTag.find(text, i) ?: break
        if (m.range.first > i) fences(text.substring(i, m.range.first), out)
        val start = m.range.last + 1
        val end = text.indexOf("<<<END>>>", start)
        val path = m.groupValues[1].trim()
        if (end < 0) { out += Part.Code(path, text.substring(start), false, true); i = text.length; break }
        out += Part.Code(path, text.substring(start, end).trimEnd(), true, true)
        i = end + "<<<END>>>".length
    }
    if (i < text.length) fences(text.substring(i), out)
    return out.filter { it !is Part.Prose || it.text.isNotBlank() }
}

private const val PREVIEW_LINES = 10

@Composable
private fun CodeCard(p: Part.Code, note: String?, canApply: Boolean, busy: Boolean, canOpen: Boolean, onApply: () -> Unit, onOpen: () -> Unit) {
    val context = LocalContext.current
    val dark = LocalIsDark.current
    val lang = remember(p.path) { Language.fromFileName(p.path.substringAfterLast('/')) }
    var expanded by remember { mutableStateOf(false) }
    var wrap by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val lineCount = remember(p.body) { p.body.count { it == '\n' } + 1 }
    val collapsible = p.done && lineCount > PREVIEW_LINES + 2

    // Colours come from BloomCode's own editor highlighter, only once the block is complete.
    val styled = remember(p.body, lang, dark, p.done) {
        if (!p.done || !lang.highlighted) AnnotatedString(p.body) else {
            val spans = Highlighter.highlight(p.body, lang)
            buildAnnotatedString {
                append(p.body)
                for (s in spans) if (s.end <= p.body.length && s.start < s.end) addStyle(SpanStyle(color = syntaxColor(s.kind, dark)), s.start, s.end)
            }
        }
    }
    val shown = remember(styled, expanded, collapsible, p.done) {
        when {
            !p.done -> AnnotatedString(p.body.split('\n').takeLast(8).joinToString("\n"))   // live tail while it types
            collapsible && !expanded -> {
                var cut = 0
                repeat(PREVIEW_LINES) { cut = styled.text.indexOf('\n', cut) + 1 }
                styled.subSequence(0, (cut - 1).coerceAtLeast(0))
            }
            else -> styled
        }
    }
    val pad = PaddingValues(horizontal = 10.dp)
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Bloom.colors.editorBg, border = BorderStroke(1.dp, Bloom.colors.divider)) {
        Column {
            Row(Modifier.fillMaxWidth().background(Bloom.colors.tile).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(if (p.edit) p.path else lang.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (p.done) "${lang.label} · $lineCount lines" else "Writing… $lineCount lines", style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                    if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = if (note.contains("⚠")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
                if (p.done) TextButton({
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("code", p.body)); copied = true
                }, contentPadding = pad) { Text(if (copied) "Copied" else "Copy") }
            }
            if (!p.done) LinearProgressIndicator(Modifier.fillMaxWidth())
            SelectionContainer {
                Text(
                    shown, Modifier.padding(12.dp).then(if (wrap) Modifier else Modifier.horizontalScroll(rememberScrollState())),
                    color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, softWrap = wrap,
                )
            }
            if (p.done) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (collapsible) TextButton({ expanded = !expanded }, contentPadding = pad) { Text(if (expanded) "Collapse" else "Show all $lineCount lines") }
                TextButton({ wrap = !wrap }, contentPadding = pad) { Text(if (wrap) "No wrap" else "Wrap") }
                TextButton({
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, p.body) }
                    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }, contentPadding = pad) { Text("Share") }
                if (canOpen) TextButton(onOpen, contentPadding = pad) { Text("Open in editor") }
                if (canApply) Button(onApply, enabled = !busy, contentPadding = pad) { Text("Apply") }
            }
        }
    }
}

@Composable
fun AiScreen(ide: IdeViewModel, onDismiss: () -> Unit, ai: AiViewModel = viewModel()) {
    LaunchedEffect(ide.current?.id) { ai.bind(ide) }
    val pendingReply = HandoffBus.pending
    LaunchedEffect(pendingReply) {
        if (pendingReply != null) { ai.importReply(ide, pendingReply); HandoffBus.pending = null; HandoffBus.openRequested = false }
    }
    var ask by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var advanced by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var viaApp by rememberSaveable { mutableStateOf(false) }
    var askOverlay by remember { mutableStateOf(false) }
    var overlayDeclined by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val list = rememberLazyListState()
    // Bloom reacts to what is going on: thinking while ChatGPT works, startled by an error, cheering when files are ready.
    val mood = when {
        ai.busy -> BloomMood.Think
        ai.error != null -> BloomMood.Surprised
        ai.notice?.startsWith("Found") == true || ai.undo != null -> BloomMood.Cheer
        ai.notice != null -> BloomMood.Wave
        else -> BloomMood.Float
    }
    LaunchedEffect(ai.chat.size) { if (ai.chat.isNotEmpty()) list.animateScrollToItem(ai.chat.lastIndex) }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BloomMascot(size = 40.dp, mood = mood, calm = true)
                    Spacer(Modifier.width(8.dp))
                    Text("Code with AI", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onDismiss) { Text("Close") }
                }
                ai.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                ai.notice?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                if (ai.email == null && !viaApp) {
                    Text("Use your ChatGPT plan to ask about and edit this project. Project files (except secrets) are sent to OpenAI.")
                    Button(ai::signIn, Modifier.fillMaxWidth()) { Text("Continue with ChatGPT") }
                    if (ai.signingIn) {
                        Text("Finish in your browser. If it says the page can’t be reached, copy its address and paste it here.")
                        OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), label = { Text("Browser address") }, singleLine = true)
                        TextButton({ ai.paste(link) }) { Text("Finish sign-in") }
                    }
                    Text("Trouble signing in? Use Fix with ChatGPT in the editor. It sends your file to the ChatGPT app and needs no sign-in.", style = MaterialTheme.typography.bodySmall)
                    TextButton({ advanced = !advanced }) { Text(if (advanced) "Hide advanced" else "Advanced (developers)") }
                    if (advanced) {
                        Text("Developers can sign in with an OpenAI API key instead. OpenAI bills it per use, separate from a ChatGPT plan.", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("API key (sk-...)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                        Button({ ai.useKey(key); key = "" }, Modifier.fillMaxWidth(), enabled = key.isNotBlank()) { Text("Use API key") }
                        TextButton({ context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://platform.openai.com/api-keys"))) }) { Text("Get an API key") }
                    }
                    TextButton({ viaApp = true }) { Text("Or use the ChatGPT app: no API, no sign-in") }
                    return@Column
                }
                if (ai.email != null) {
                    Text(if (ai.email == "API key") "Using your OpenAI API key" else "Using ChatGPT plan · ${ai.email}", style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ menu = true }) { Text(ai.model?.second ?: "Loading models", maxLines = 1, softWrap = false) }
                        DropdownMenu(menu, { menu = false }) { ai.models.forEach { DropdownMenuItem({ Text(it.second) }, { ai.model = it; menu = false }) } }
                        TextButton({ context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if (ai.email == "API key") "https://platform.openai.com/usage" else "https://chatgpt.com/settings/usage"))) }) { Text("Manage usage", maxLines = 1, softWrap = false) }
                        TextButton(ai::signOut) { Text("Sign out", maxLines = 1, softWrap = false) }
                    }
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ChatGPT app mode: no API needed", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton({ viaApp = false }) { Text("Sign in instead") }
                }
                if (ai.chat.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        BloomSpot(mood, size = 140.dp)
                        Text(
                            if (ai.email != null) "What should we build or fix?" else "Type a request and I'll hand it to the ChatGPT app.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                } else LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(ai.chat) { m ->
                        Column {
                            Text(if (m.user) "You" else "ChatGPT", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            parts(m.text).forEach { part ->
                                when (part) {
                                    is Part.Prose -> SelectionContainer { Text(part.text.trim()) }
                                    is Part.Code -> CodeCard(
                                        part,
                                        note = if (!part.edit) null else if (m.edits.containsKey(part.path)) m.notes[part.path] else if (m.notes.containsKey(part.path)) "Applied" else null,
                                        canApply = part.edit && m.edits.containsKey(part.path),
                                        busy = ai.busy,
                                        canOpen = part.edit && ide.files?.let { f -> File(f.root, part.path).let { x -> f.inside(x) && x.isFile } } == true,
                                        onApply = { ai.apply(ide, m, part.path) },
                                        onOpen = { ide.files?.let { f -> ide.openFile(File(f.root, part.path)); onDismiss() } },
                                    )
                                }
                            }
                            if (m.edits.isNotEmpty()) Button({ ai.apply(ide, m) }, enabled = !ai.busy) { Text("Apply changes to ${m.edits.keys.joinToString()}") }
                        }
                    }
                }
                if (ai.undo != null) TextButton({ ai.undoLast(ide) }) { Text("Undo last apply") }
                OutlinedTextField(ask, { ask = it }, Modifier.fillMaxWidth(), placeholder = { Text("What should I build or fix?") }, maxLines = 5)
                if (ai.email != null) Button({ if (ai.busy) ai.stop() else { ai.send(ide, ask.trim()); ask = "" } }, Modifier.fillMaxWidth(), enabled = ai.busy || (ask.isNotBlank() && ai.model != null)) { Text(if (ai.busy) "Stop" else "Send") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({
                        if (!Settings.canDrawOverlays(context) && !overlayDeclined) askOverlay = true
                        else { ai.handoff(ide, ask.trim()); HandoffService.start(context); ask = "" }
                    }, Modifier.weight(1f), enabled = ask.isNotBlank() && !ai.busy) { Text("Ask in ChatGPT app") }
                    OutlinedButton({
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        ai.importReply(ide, cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty())
                    }, Modifier.weight(1f)) { Text("Import reply") }
                }
                if (askOverlay) AlertDialog(
                    onDismissRequest = { askOverlay = false },
                    title = { Text("Show an Import button over ChatGPT?") },
                    text = { Text("BloomCode can float a small Import button on top of the ChatGPT app. When ChatGPT is done, copy its reply and tap the button to jump back with the files ready to apply. This needs the “Display over other apps” permission. Without it you get a notification button instead.") },
                    confirmButton = { TextButton({ askOverlay = false; context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))) }) { Text("Allow") } },
                    dismissButton = { TextButton({ askOverlay = false; overlayDeclined = true; ai.handoff(ide, ask.trim()); HandoffService.start(context); ask = "" }) { Text("Notification only") } },
                )
            }
        }
    }
}
