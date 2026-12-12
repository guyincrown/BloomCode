package com.bloomcode.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.git.*
import com.bloomcode.ide.rpc.*
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.BloomShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun GitScreen(vm: IdeViewModel, bottomInset: Dp) {
    val project = vm.current
    var showClone by remember { mutableStateOf(false) }
    if (project == null) {
        Column(Modifier.fillMaxSize()) {
            BloomTopBar("Git")
            EmptyState(Icons.Rounded.AccountTree, "No project open", "Open a project to use Git, or clone a repository from GitHub.", actionLabel = "Clone a repository", onAction = { showClone = true })
        }
        if (showClone) CloneDialog(vm) { showClone = false }
        return
    }
    val dir = remember(project.id) { vm.c.projects.dir(project) }
    val git = vm.c.git
    val scope = rememberCoroutineScope()
    var status by remember(project.id) { mutableStateOf<GitStatus?>(null) }
    var isRepo by remember(project.id) { mutableStateOf(git.isRepo(dir)) }
    var working by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    var sheet by remember { mutableStateOf<String?>(null) }
    var diffText by remember { mutableStateOf<Pair<String, String>?>(null) }
    var discard by remember { mutableStateOf<FileChange?>(null) }
    var branches by remember { mutableStateOf<List<BranchInfo>>(emptyList()) }
    var commits by remember { mutableStateOf<List<CommitInfo>>(emptyList()) }
    var hasToken by remember { mutableStateOf(vm.c.secrets.gitToken() != null) }

    fun refresh() { scope.launch {
        isRepo = git.isRepo(dir)
        status = if (isRepo) try { withContext(Dispatchers.IO) { git.status(dir) } } catch (e: Exception) { vm.toast(e.message ?: "Git error"); null } else null
    } }
    LaunchedEffect(project.id) { refresh() }

    fun <T> run(label: String, job: com.bloomcode.ide.rpc.JobKind? = null, block: () -> T, ok: (T) -> Unit = {}) {
        if (working != null) return
        working = label
        val id = "git-${System.nanoTime()}"
        if (job != null) RpcManager.post(IdeEvent.JobStarted(id, job))
        scope.launch {
            try { val r = withContext(Dispatchers.IO) { block() }; if (job != null) RpcManager.post(IdeEvent.JobFinished(id, true)); ok(r) }
            catch (e: Exception) { if (job != null) RpcManager.post(IdeEvent.JobFinished(id, false)); vm.toast(e.message ?: "Git error") }
            finally { working = null; refresh() }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BloomTopBar("Git", subtitle = working ?: status?.branch ?: project.name, actions = {
            if (isRepo) BloomIconButton(Icons.Rounded.AccountTree, "Branches", { run("Loading", block = { git.branches(dir) }) { branches = it; sheet = "branches" } })
            BloomIconButton(Icons.Rounded.MoreVert, "More", { sheet = "more" })
        })
        if (!isRepo) {
            EmptyState(Icons.Rounded.AccountTree, "Not a Git repository", "Initialize Git in this project to track changes, then add a GitHub remote to push.", actionLabel = "Initialize repository",
                onAction = { run("Initializing", block = { git.init(dir) }) { RpcManager.post(IdeEvent.Git(GitAction.Init)); vm.refreshTree() } })
        } else {
            val st = status
            if (st == null) LoadingState() else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomInset + 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { QuickPushCard(vm, project) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BloomChip("Pull", false, { run("Pulling", JobKind.GitPull, { git.pull(dir) }) { vm.toast(it); vm.refreshTree() } }, leading = Icons.Rounded.South)
                            BloomChip("Push", false, { if (!hasToken) sheet = "token" else run("Pushing", JobKind.GitPush, { git.push(dir) }) { vm.toast(it) } }, leading = Icons.Rounded.North)
                            BloomChip("Fetch", false, { run("Fetching", JobKind.GitFetch, { git.fetch(dir) }) { vm.toast(it) } }, leading = Icons.Rounded.Sync)
                            BloomChip("History", false, { run("Loading", block = { git.log(dir) }) { commits = it; sheet = "log" } }, leading = Icons.Rounded.History)
                        }
                        if (st.ahead > 0 || st.behind > 0) Text("${st.ahead} to push · ${st.behind} to pull", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
                        if (!st.hasRemote) Text("No remote yet. Add a GitHub URL under More > Remote.", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.warning)
                        BloomTextField(message, { message = it }, placeholder = "Commit message", singleLine = false)
                        BloomButton("Commit", {
                            val staged = st.changes.any { it.staged }
                            if (message.isBlank()) vm.toast("Write a commit message")
                            else run("Committing", JobKind.GitCommit, { if (!staged) git.stageAll(dir); git.commit(dir, message.trim()) }) { vm.toast("Committed $it"); message = "" }
                        }, Modifier.fillMaxWidth(), Icons.Rounded.Check, enabled = st.changes.isNotEmpty())
                        BloomButton("Commit & push", {
                            if (!hasToken || !st.hasRemote || vm.c.settings.gitName.isBlank() || vm.c.settings.gitEmail.isBlank()) sheet = "setup"
                            else if (working == null) {
                                val m = message
                                scope.launch { vm.saveAllBlocking(); run("Pushing", JobKind.GitPush, { commitAndPush(git, dir, m) }) { vm.toast(it); message = ""; vm.refreshTree() } }
                            }
                        }, Modifier.fillMaxWidth(), Icons.Rounded.North, secondary = true, enabled = working == null)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Changes (${st.changes.size})", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Bloom.colors.muted)
                            if (st.changes.isNotEmpty()) TextButton({ run("Staging", block = { git.stageAll(dir) }) {} }) { Text("Stage all") }
                        }
                        if (st.changes.isEmpty()) Text("Working tree clean.", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
                    }
                }
                items(st.changes, key = { it.path + it.staged }) { ch ->
                    Row(Modifier.fillMaxWidth().clip(BloomShape.tile).background(Bloom.colors.tile).padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(when (ch.kind) { ChangeKind.Added -> "A"; ChangeKind.Modified -> "M"; ChangeKind.Removed -> "D"; ChangeKind.Untracked -> "U"; ChangeKind.Conflict -> "!"; ChangeKind.Missing -> "D" },
                            color = if (ch.staged) Bloom.colors.success else Bloom.colors.warning, fontFamily = FontFamily.Monospace)
                        Text(ch.path, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        BloomIconButton(Icons.Rounded.Difference, "Diff ${ch.path}", { run("Diff", block = { git.diff(dir, ch) }) { diffText = ch.path to it.ifBlank { "(no textual changes)" } } }, filled = false)
                        BloomIconButton(if (ch.staged) Icons.Rounded.RemoveCircleOutline else Icons.Rounded.AddCircleOutline, if (ch.staged) "Unstage" else "Stage", {
                            run("Updating", block = { if (ch.staged) git.unstage(dir, listOf(ch.path)) else git.stage(dir, listOf(ch.path)) }) {}
                        }, filled = false)
                        if (!ch.staged) BloomIconButton(Icons.Rounded.Undo, "Discard", { discard = ch }, filled = false)
                    }
                }
            }
        }
    }

    when (sheet) {
        "branches" -> BloomSheet({ sheet = null }) {
            var newBranch by remember { mutableStateOf("") }
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Branches", style = MaterialTheme.typography.titleLarge)
                branches.forEach { b ->
                    SettingsRow(if (b.current) Icons.Rounded.CheckCircle else Icons.Rounded.AccountTree, b.name, if (b.remote) "remote" else if (b.current) "current" else null,
                        onClick = if (b.current || b.remote) null else ({ sheet = null; guardTabs(vm) { run("Switching", block = { git.checkout(dir, b.name) }) { RpcManager.post(IdeEvent.Git(GitAction.BranchSwitched)); vm.refreshTree() } } }),
                        trailing = if (!b.current && !b.remote) ({ BloomIconButton(Icons.Rounded.Delete, "Delete ${b.name}", { sheet = null; run("Deleting", block = { git.deleteBranch(dir, b.name) }) {} }, filled = false) }) else null)
                }
                BloomTextField(newBranch, { newBranch = it }, placeholder = "New branch name")
                BloomButton("Create and switch", {
                    if (newBranch.isNotBlank()) { val n = newBranch.trim(); sheet = null; run("Creating", block = { git.createBranch(dir, n, true) }) { RpcManager.post(IdeEvent.Git(GitAction.BranchCreated)) } }
                }, Modifier.fillMaxWidth(), Icons.Rounded.Add)
            }
        }
        "log" -> BloomSheet({ sheet = null }) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("History", style = MaterialTheme.typography.titleLarge)
                if (commits.isEmpty()) Text("No commits yet.", color = Bloom.colors.muted)
                commits.forEach { c -> SettingsRow(Icons.Rounded.Commit, c.message.lineSequence().first(), "${c.id.take(7)} · ${c.author} · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(c.time))}") }
            }
        }
        "token" -> InputDialog("GitHub access token", "", "Save", { vm.c.secrets.setGitToken(it); hasToken = true; sheet = null }, { sheet = null }, placeholder = "ghp_… or github_pat_…", secret = true,
            message = "Create a fine-grained token with Contents: read and write for your repository at github.com/settings/tokens. It is stored encrypted on this device and is never logged.")
        "remote" -> InputDialog("Remote URL (origin)", status?.remoteUrl.orEmpty(), "Save", { u -> sheet = null; run("Saving", block = { git.setRemote(dir, u) }) {} }, { sheet = null }, placeholder = "https://github.com/user/repo.git", validate = { if (!it.startsWith("https://")) "Use an https:// URL" else null })
        "setup" -> GitSetupSheet(vm, dir, { sheet = null }) { hasToken = vm.c.secrets.gitToken() != null; refresh() }
        "identity" -> IdentitySheet(vm) { sheet = null }
        "clone" -> CloneDialog(vm) { sheet = null }
        "more" -> BloomSheet({ sheet = null }) {
            Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
                if (isRepo) SettingsRow(Icons.Rounded.Link, "Remote", status?.remoteUrl ?: "Not set", onClick = { sheet = "remote" })
                SettingsRow(Icons.Rounded.Tune, "GitHub setup", "Repository URL, token, name and email in one place", onClick = { sheet = "setup" })
                SettingsRow(Icons.Rounded.Key, "GitHub token", if (hasToken) "Saved (encrypted)" else "Needed to push and clone private repos", onClick = { sheet = "token" },
                    trailing = if (hasToken) ({ TextButton({ vm.c.secrets.setGitToken(null); hasToken = false; sheet = null }) { Text("Remove", color = MaterialTheme.colorScheme.error) } }) else null)
                SettingsRow(Icons.Rounded.Person, "Commit identity", "Name and email on your commits", onClick = { sheet = "identity" })
                SettingsRow(Icons.Rounded.CloudDownload, "Clone a repository", "Creates a new project", onClick = { sheet = "clone" })
            }
        }
    }
    diffText?.let { (name, text) ->
        BloomSheet({ diffText = null }) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
                    text.lines().forEach { l ->
                        Text(l.ifEmpty { " " }, fontFamily = FontFamily.Monospace, fontSize = 12.sp, softWrap = false,
                            color = when { l.startsWith("+") && !l.startsWith("+++") -> Bloom.colors.success; l.startsWith("-") && !l.startsWith("---") -> MaterialTheme.colorScheme.error; l.startsWith("@@") -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.onSurface })
                    }
                }
            }
        }
    }
    discard?.let { ch -> ConfirmDialog("Discard changes?", "\"${ch.path}\" will be restored to the last commit (untracked files are deleted). This cannot be undone.", "Discard", { discard = null; run("Discarding", block = { git.discard(dir, ch) }) { vm.refreshTree() } }, { discard = null }, destructive = true) }
}

private fun guardTabs(vm: IdeViewModel, block: () -> Unit) = vm.guardUnsaved("Switch branch", block)

@Composable
private fun IdentitySheet(vm: IdeViewModel, onDismiss: () -> Unit) {
    val s by vm.settings.collectAsState()
    var name by remember { mutableStateOf(s.gitName) }
    var email by remember { mutableStateOf(s.gitEmail) }
    BloomSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Commit identity", style = MaterialTheme.typography.titleLarge)
            BloomTextField(name, { name = it }, placeholder = "Name")
            BloomTextField(email, { email = it }, placeholder = "Email", keyboardType = androidx.compose.ui.text.input.KeyboardType.Email)
            BloomButton("Save", { vm.set(com.bloomcode.ide.data.Keys.gitName, name.trim()); vm.set(com.bloomcode.ide.data.Keys.gitEmail, email.trim()); onDismiss() }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun CloneDialog(vm: IdeViewModel, onDismiss: () -> Unit) {
    var url by remember { mutableStateOf("") }
    InputDialog("Clone repository", "", "Clone", { u ->
        val name = u.trimEnd('/').substringAfterLast('/').removeSuffix(".git").ifBlank { "repo" }
        onDismiss(); vm.cloneInto(u, name) {}
    }, onDismiss, placeholder = "https://github.com/user/repo.git", message = "Private repositories need a GitHub token (Git > More).",
        validate = { if (!it.startsWith("https://")) "Use an https:// URL" else null })
}
