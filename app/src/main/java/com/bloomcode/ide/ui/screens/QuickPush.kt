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
    if (st.changes.isNotEmpty() || st.merging) {
        if (st.changes.isNotEmpty()) git.stageAll(dir)
        val msg = message.trim().ifEmpty {
            if (st.merging) "Merge remote changes" else if (st.changes.size == 1) "Update ${st.changes[0].path.substringAfterLast('/')}" else "Update ${st.changes.size} files"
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

/** Everything needed to push, in one place: repository URL and GitHub token. Name and email are optional. */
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
        remote = withContext(Dispatchers.IO) { try { if (git.isRepo(dir)) git.status(dir).remoteUrl.orEmpty() else "" } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { "" } }
    }
    BloomSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("GitHub setup", style = MaterialTheme.typography.titleLarge)
            BloomTextField(remote, { remote = it; error = null }, placeholder = "https://github.com/you/your-bot.git", label = "Repository URL", monospace = true)
            BloomTextField(token, { token = it; error = null }, placeholder = if (hasToken) "Saved. Leave empty to keep it" else "ghp_… or github_pat_…", label = "GitHub access token", secret = true, monospace = true)
            Text("Fine-grained token with Contents: read and write. Stored encrypted on this phone.", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            BloomTextField(name, { name = it; error = null }, placeholder = "From your GitHub account", label = "Commit name (optional)")
            BloomTextField(email, { email = it; error = null }, placeholder = "From your GitHub account", label = "Commit email (optional)", keyboardType = androidx.compose.ui.text.input.KeyboardType.Email)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
            BloomButton(if (saving) "Saving…" else "Save", {
                val u = remote.trim()
                when {
                    saving -> {}
                    u.isEmpty() -> error = "Enter your GitHub repository URL"
                    !u.startsWith("https://") -> error = "Use an https:// URL, like https://github.com/you/your-bot.git"
                    token.isBlank() && !hasToken -> error = "Paste a GitHub access token"
                    else -> {
                        saving = true
                        if (token.isNotBlank()) { vm.c.secrets.setGitToken(token.trim()); vm.c.secrets.setGithubLogin(null); vm.c.secrets.syncRedactor() }
                        vm.set(Keys.gitName, name.trim()); vm.set(Keys.gitEmail, email.trim())
                        vm.c.settings = vm.c.settings.copy(gitName = name.trim(), gitEmail = email.trim())
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { if (!git.isRepo(dir)) git.init(dir); git.setRemote(dir, u) }
                                vm.toast("GitHub is ready"); onSaved(); onDismiss()
                            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "Could not save"; saving = false }
                        }
                    }
                }
            }, Modifier.fillMaxWidth(), Icons.Rounded.Check, enabled = !saving)
        }
    }
}
