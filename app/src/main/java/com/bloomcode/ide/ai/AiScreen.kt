package com.bloomcode.ide.ai

import androidx.compose.ui.text.input.PasswordVisualTransformation
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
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
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Msg(val user: Boolean, val text: String, val edits: Map<String, String> = emptyMap(), val seen: Map<String, String> = emptyMap())

private val Block = Regex("<<<FILE (.+?)>>>\\r?\\n(.*?)\\r?\\n?<<<END>>>", RegexOption.DOT_MATCHES_ALL)
private val Secret = Regex("(^|/)(\\.env[^/]*|[^/]*\\.(pem|key|jks|keystore|p12)|id_rsa[^/]*|[^/]*(credential|secret)[^/]*)$", RegexOption.IGNORE_CASE)
private val Skip = setOf(".git", "node_modules", "build", "dist", ".gradle")
private const val RULES = "You are the coding assistant inside the BloomCode mobile IDE. Be brief. To create or change a file, output its COMPLETE new content as:\n<<<FILE relative/path>>>\ncontent\n<<<END>>>\nUse paths relative to the project root and never add a new top-level project folder. Only rewrite an existing file if its content was given to you."

class AiViewModel(app: Application) : AndroidViewModel(app) {
    var chat by mutableStateOf(listOf<Msg>()); private set
    var models by mutableStateOf(listOf<Pair<String, String>>()); private set
    var model by mutableStateOf<Pair<String, String>?>(null)
    var busy by mutableStateOf(false); private set
    var signingIn by mutableStateOf(false); private set
    var email by mutableStateOf<String?>(null); private set
    var error by mutableStateOf<String?>(null); private set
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
                busy = false
                chat = base + Msg(false, reply, edits, seen)
            }
            busy = false
        }
    }

    /** Writes the proposed files into the open project. Refuses anything unsafe or changed since it was read. */
    fun apply(ide: IdeViewModel, m: Msg) = viewModelScope.launch {
        attempt {
            val files = ide.files ?: return@attempt
            ide.saveAllBlocking()
            val old = withContext(Dispatchers.IO) {
                val targets = m.edits.map { (rel, text) ->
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
            chat = chat.map { if (it === m) it.copy(edits = emptyMap()) else it }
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

@Composable
fun AiScreen(ide: IdeViewModel, onDismiss: () -> Unit, ai: AiViewModel = viewModel()) {
    LaunchedEffect(ide.current?.id) { ai.bind(ide) }
    var ask by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var advanced by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val list = rememberLazyListState()
    LaunchedEffect(ai.chat.size) { if (ai.chat.isNotEmpty()) list.animateScrollToItem(ai.chat.lastIndex) }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row { Text("Code with AI", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); TextButton(onDismiss) { Text("Close") } }
                ai.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (ai.email == null) {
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
                    return@Column
                }
                Text(if (ai.email == "API key") "Using your OpenAI API key" else "Using ChatGPT plan · ${ai.email}", style = MaterialTheme.typography.bodySmall)
                Row {
                    TextButton({ menu = true }) { Text(ai.model?.second ?: "Loading models") }
                    DropdownMenu(menu, { menu = false }) { ai.models.forEach { DropdownMenuItem({ Text(it.second) }, { ai.model = it; menu = false }) } }
                    TextButton({ context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if (ai.email == "API key") "https://platform.openai.com/usage" else "https://chatgpt.com/settings/usage"))) }) { Text("Manage usage") }
                    TextButton(ai::signOut) { Text("Sign out") }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(ai.chat) { m ->
                        Column {
                            Text(if (m.user) "You" else "ChatGPT", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            SelectionContainer { Text(m.text) }
                            if (m.edits.isNotEmpty()) Button({ ai.apply(ide, m) }, enabled = !ai.busy) { Text("Apply changes to ${m.edits.keys.joinToString()}") }
                        }
                    }
                }
                if (ai.undo != null) TextButton({ ai.undoLast(ide) }) { Text("Undo last apply") }
                OutlinedTextField(ask, { ask = it }, Modifier.fillMaxWidth(), placeholder = { Text("What should I build or fix?") }, maxLines = 5)
                Button({ if (ai.busy) ai.stop() else { ai.send(ide, ask.trim()); ask = "" } }, Modifier.fillMaxWidth(), enabled = ai.busy || (ask.isNotBlank() && ai.model != null)) { Text(if (ai.busy) "Stop" else "Send") }
            }
        }
    }
}
