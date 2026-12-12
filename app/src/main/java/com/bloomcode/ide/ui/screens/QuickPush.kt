package com.bloomcode.ide.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.data.IdeException
import com.bloomcode.ide.data.Keys
import com.bloomcode.ide.data.Project
import com.bloomcode.ide.git.GitManager
import com.bloomcode.ide.git.GitStatus
import com.bloomcode.ide.rpc.IdeEvent
import com.bloomcode.ide.rpc.JobKind
import com.bloomcode.ide.rpc.RpcManager
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Makes sure secrets and installed packages are never pushed by accident. Returns true when .gitignore was changed. */
fun ensureGitIgnore(dir: File): Boolean {
    val f = File(dir, ".gitignore")
    val existing = if (f.isFile) f.readText() else ""
    val have = existing.lines().map { it.trim() }
    val missing = listOf(".env", "node_modules/").filter { w ->
        val bare = w.trimEnd('/')
        have.none { it == w || it == bare || it == "/$w" || it == "/$bare" }
    }
    if (missing.isEmpty()) return false
    val prefix = if (existing.isNotEmpty() && !existing.endsWith("\n")) "\n" else ""
    f.appendText(prefix + missing.joinToString("\n") + "\n")
    return true
}

/** Saves nothing itself (callers save open editors first). Stages everything, commits when there are changes, then pushes. */
fun commitAndPush(git: GitManager, dir: File, message: String): String {
    if (!git.isRepo(dir)) throw IdeException("This project is not a Git repository yet. Use GitHub setup.")
    val parts = ArrayList<String>()
    if (ensureGitIgnore(dir)) parts += "Added .env and node_modules to .gitignore"
    val st = git.status(dir)
    if (st.changes.isNotEmpty()) {
        git.stageAll(dir)
        val msg = message.trim().ifEmpty {
            if (st.changes.size == 1) "Update ${st.changes[0].path.substringAfterLast('/')}" else "Update ${st.changes.size} files"
        }
        parts += "Committed ${git.commit(dir, msg)}"
    }
    try { parts += git.push(dir) }
    catch (e: IdeException) {
        val done = parts.lastOrNull { it.startsWith("Committed") }
        throw IdeException(if (done != null) "$done, but the push failed: ${e.message}" else (e.message ?: "Push failed"))
    }
    return parts.joinToString(" · ")
}

/** One-tap GitHub card for the Bot screen: shows what changed, commits everything and pushes. */
@Composable
fun QuickPushCard(vm: IdeViewModel, project: Project) {
    val dir = remember(project.id) { vm.c.projects.dir(project) }
    val git = vm.c.git
    val scope = rememberCoroutineScope()
    val s by vm.settings.collectAsState()
    var isRepo by remember(project.id) { mutableStateOf(false) }
    var status by remember(project.id) { mutableStateOf<GitStatus?>(null) }
    var working by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    var setup by remember { mutableStateOf(false) }
    var tokenTick by remember { mutableIntStateOf(0) }

    fun refresh() { scope.launch {
        isRepo = withContext(Dispatchers.IO) { git.isRepo(dir) }
        status = if (isRepo) try { withContext(Dispatchers.IO) { git.status(dir) } } catch (e: Exception) { null } else null
    } }
    LaunchedEffect(project.id) { refresh() }

    val hasToken = remember(tokenTick, setup) { vm.c.secrets.gitToken() != null }
    val identityOk = s.gitName.isNotBlank() && s.gitEmail.isNotBlank()
    val ready = isRepo && status?.hasRemote == true && hasToken && identityOk

    fun act(label: String, job: JobKind, onOk: () -> Unit = {}, block: () -> String) {
        if (working != null) return
        working = label
        val id = "git-${System.nanoTime()}"
        RpcManager.post(IdeEvent.JobStarted(id, job))
        scope.launch {
            var ok = false
            try {
                vm.saveAllBlocking()
                val r = withContext(Dispatchers.IO) { block() }
                ok = true; vm.toast(r); onOk()
            } catch (e: Exception) { vm.toast(e.message ?: "Git error") }
            finally { RpcManager.post(IdeEvent.JobFinished(id, ok)); working = null; refresh() }
        }
    }

    SettingsCard {
        val st = status
        SettingsRow(
            Icons.Rounded.CloudUpload, "GitHub",
            when {
                !ready && !isRepo -> "Not connected yet"
                !ready -> "Needs a repository URL, token, name and email"
                st == null -> "Checking…"
                else -> "${st.branch ?: "detached"} · ${st.changes.size} changed · ${st.ahead} to push · ${st.behind} to pull"
            },
        )
        Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ready) BloomTextField(message, { message = it }, placeholder = "Commit message (optional)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (!ready) BloomButton("Set up GitHub", { setup = true }, Modifier.weight(1f), Icons.Rounded.Link)
                else {
                    BloomButton(working ?: "Commit & push", {
                        val m = message
                        act("Pushing…", JobKind.GitPush, onOk = { message = "" }) { commitAndPush(git, dir, m) }
                    }, Modifier.weight(1f), Icons.Rounded.North, enabled = working == null)
                    BloomButton("Pull", { act("Pulling…", JobKind.GitPull, onOk = { vm.refreshTree() }) { git.pull(dir) } }, Modifier.weight(1f), Icons.Rounded.South, secondary = true, enabled = working == null)
                }
            }
            if (ready) Text("Your bot token and other variables stay encrypted on this phone and are never pushed. .env and node_modules are kept out of commits.", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
        }
    }
    if (setup) GitSetupSheet(vm, dir, { setup = false }) { tokenTick++; refresh() }
}

/** Everything needed to push, in one place: repository URL, GitHub token, commit name and email. */
@Composable
fun GitSetupSheet(vm: IdeViewModel, dir: File, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val git = vm.c.git
    val scope = rememberCoroutineScope()
    val s by vm.settings.collectAsState()
    var remote by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(s.gitName) }
    var email by remember { mutableStateOf(s.gitEmail) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val hasToken = remember { vm.c.secrets.gitToken() != null }
    LaunchedEffect(dir) {
        remote = withContext(Dispatchers.IO) { try { if (git.isRepo(dir)) git.status(dir).remoteUrl.orEmpty() else "" } catch (e: Exception) { "" } }
    }
    BloomSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("GitHub setup", style = MaterialTheme.typography.titleLarge)
            Text("Fill this in once, then Commit & push works in one tap.", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
            BloomTextField(remote, { remote = it; error = null }, placeholder = "https://github.com/you/your-bot.git", label = "Repository URL", monospace = true)
            BloomTextField(token, { token = it; error = null }, placeholder = if (hasToken) "Saved. Leave empty to keep it" else "ghp_… or github_pat_…", label = "GitHub access token", secret = true, monospace = true)
            Text("Create a fine-grained token with Contents: read and write for this repository at github.com/settings/tokens. It is stored encrypted on this device.", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            BloomTextField(name, { name = it; error = null }, placeholder = "Your name", label = "Commit name")
            BloomTextField(email, { email = it; error = null }, placeholder = "you@example.com", label = "Commit email", keyboardType = androidx.compose.ui.text.input.KeyboardType.Email)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
            BloomButton(if (saving) "Saving…" else "Save", {
                val u = remote.trim()
                when {
                    saving -> {}
                    u.isEmpty() -> error = "Enter your GitHub repository URL"
                    !u.startsWith("https://") -> error = "Use an https:// URL, like https://github.com/you/your-bot.git"
                    name.isBlank() || email.isBlank() -> error = "Enter the name and email for your commits"
                    token.isBlank() && !hasToken -> error = "Paste a GitHub access token"
                    else -> {
                        saving = true
                        if (token.isNotBlank()) vm.c.secrets.setGitToken(token.trim())
                        vm.set(Keys.gitName, name.trim()); vm.set(Keys.gitEmail, email.trim())
                        vm.c.settings = vm.c.settings.copy(gitName = name.trim(), gitEmail = email.trim())
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { if (!git.isRepo(dir)) git.init(dir); git.setRemote(dir, u) }
                                vm.toast("GitHub is ready"); onSaved(); onDismiss()
                            } catch (e: Exception) { error = e.message ?: "Could not save"; saving = false }
                        }
                    }
                }
            }, Modifier.fillMaxWidth(), Icons.Rounded.Check, enabled = !saving)
        }
    }
}

/** Parses KEY=value lines (comments, `export`, quotes allowed). Keys are upper-cased like the editor does. */
internal fun parseEnvText(text: String): List<Pair<String, String>> =
    text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.mapNotNull { line ->
        val l = line.removePrefix("export ").trim()
        val i = l.indexOf('=')
        if (i <= 0) null else {
            val k = l.substring(0, i).trim().uppercase().filter { it.isLetterOrDigit() || it == '_' }
            var v = l.substring(i + 1).trim()
            if (v.length >= 2 && ((v.first() == '"' && v.last() == '"') || (v.first() == '\'' && v.last() == '\''))) v = v.substring(1, v.length - 1)
            if (k.isEmpty()) null else k to v
        }
    }.toList()

internal fun looksSecret(key: String) = listOf("TOKEN", "SECRET", "KEY", "PASSWORD", "PASS", "WEBHOOK").any { key.contains(it) }
