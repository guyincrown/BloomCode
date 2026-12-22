package com.bloomcode.ide.ui.screens

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.Box
import com.bloomcode.ide.ui.components.pressBounce
import com.bloomcode.ide.ui.components.BloomChip
import com.bloomcode.ide.ui.components.BloomButton
import com.bloomcode.ide.ui.components.hairline
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
        NoProject(vm, bottomInset) { showClone = true }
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
    var discardAll by remember { mutableStateOf(false) }
    var branches by remember { mutableStateOf<List<BranchInfo>>(emptyList()) }
    var burst by remember { mutableIntStateOf(0) }
    var commits by remember { mutableStateOf<List<CommitInfo>>(emptyList()) }
    var hasToken by remember { mutableStateOf(vm.c.secrets.gitToken() != null) }
    var blocked by remember { mutableStateOf<com.bloomcode.ide.hub.SecretBlockedException?>(null) }
    var retryBlocked by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun refresh() { scope.launch {
        isRepo = git.isRepo(dir)
        status = if (isRepo) try { withContext(Dispatchers.IO) { git.status(dir) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { vm.toast(e.message ?: "Git error"); null } else null
    } }
    LaunchedEffect(project.id) { refresh() }

    fun <T> run(label: String, job: com.bloomcode.ide.rpc.JobKind? = null, block: () -> T, newCommit: Boolean = false, ok: (T) -> Unit = {}) {
        if (working != null) return
        working = label
        val id = "git-${System.nanoTime()}"
        scope.launch {
            if (job != null) {
                val number = if (job == com.bloomcode.ide.rpc.JobKind.GitCommit || job == com.bloomcode.ide.rpc.JobKind.GitPush)
                    withContext(Dispatchers.IO) { git.commitCount(dir) } + (if (newCommit) 1 else 0) else null
                RpcManager.post(IdeEvent.JobStarted(id, job, commit = number?.takeIf { it > 0 }))
            }
            try { val r = withContext(Dispatchers.IO) { block() }; if (job != null) RpcManager.post(IdeEvent.JobFinished(id, true)); ok(r) }
            catch (e: com.bloomcode.ide.hub.SecretBlockedException) {
                if (job != null) RpcManager.post(IdeEvent.JobFinished(id, false))
                blocked = e
                retryBlocked = { git.allowSecretsOnce = true; run(label, job, block, newCommit, ok) }
            }
            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { if (job != null) RpcManager.post(IdeEvent.JobFinished(id, false)); vm.toast(e.message ?: "Git error") }
            finally { working = null; refresh() }
        }
    }

    val appSettings by vm.settings.collectAsState()
    val identityOk = hasToken || appSettings.gitName.isNotBlank() && appSettings.gitEmail.isNotBlank()
    val ready = hasToken && status?.hasRemote == true && identityOk

    blocked?.let { b ->
        SecretGuardDialog(
            b.findings,
            onIgnore = { f -> blocked = null; retryBlocked = null; run("Updating .gitignore", block = { com.bloomcode.ide.hub.SecretGuard.addToGitignore(dir, f); git.unstage(dir, listOf(f)) }) {} },
            onUnstage = { f -> blocked = null; retryBlocked = null; run("Unstaging", block = { git.unstage(dir, listOf(f)) }) {} },
            onAnyway = { val r = retryBlocked; blocked = null; retryBlocked = null; r?.invoke() },
            onDismiss = { blocked = null; retryBlocked = null },
        )
    }

    Column(Modifier.fillMaxSize()) {
        BloomTopBar("Git", subtitle = working ?: project.name, actions = {
            if (isRepo) BloomIconButton(Icons.Rounded.AccountTree, "Branches", { run("Loading", block = { git.branches(dir) }) { branches = it; sheet = "branches" } })
            BloomIconButton(Icons.Rounded.MoreVert, "More", { sheet = "more" })
        })
        ProjectPicker(vm)
        if (!isRepo) {
            EmptyState(Icons.Rounded.AccountTree, "Not a repository", "Initialize Git to track changes.", actionLabel = "Initialize", mood = BloomMood.Think,
                onAction = { run("Initializing", block = { git.init(dir) }) { RpcManager.post(IdeEvent.Git(GitAction.Init)); vm.refreshTree() } })
        } else {
            val st = status
            if (st == null) LoadingState() else {
                val staged = st.changes.filter { it.staged }
                val unstaged = st.changes.filter { !it.staged }
                val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (newUi) item(key = "branch-scroller") {
                        LaunchedEffect(st) { runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { git.branches(dir) } }.onSuccess { branches = it } }
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            branches.filter { !it.remote }.sortedByDescending { it.current }.forEach { b ->
                                BloomChip(b.name, b.current, {
                                    if (!b.current && working == null) guardTabs(vm) { run("Switching", block = { git.checkout(dir, b.name) }) { RpcManager.post(IdeEvent.Git(GitAction.BranchSwitched)); vm.refreshTree() } }
                                }, leading = Icons.Rounded.AccountTree)
                            }
                        }
                    }
                    item(key = "head") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(BloomShape.cardLarge).background(Bloom.colors.field).hairline(BloomShape.cardLarge).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.AccountTree, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(st.branch ?: "detached", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                if (st.ahead > 0) Tag("${st.ahead} to push")
                                if (st.behind > 0) Tag("${st.behind} to pull")
                            }
                            Text(st.remoteUrl?.removePrefix("https://")?.removeSuffix(".git") ?: "No remote", style = MaterialTheme.typography.labelMedium, color = if (st.hasRemote) Bloom.colors.muted else Bloom.colors.warning, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            if (newUi) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BloomButton("Pull", { run("Pulling", JobKind.GitPull, { git.pull(dir) }) { vm.toast(it); vm.refreshTree() } }, Modifier.weight(1f), Icons.Rounded.South, secondary = true)
                                BloomButton("Push", { if (!hasToken) sheet = "setup" else run("Pushing", JobKind.GitPush, { git.push(dir) }) { vm.toast(it) } }, Modifier.weight(1f), Icons.Rounded.North)
                            }
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!newUi) {
                                BloomChip("Pull", false, { run("Pulling", JobKind.GitPull, { git.pull(dir) }) { vm.toast(it); vm.refreshTree() } }, leading = Icons.Rounded.South)
                                BloomChip("Push", false, { if (!hasToken) sheet = "setup" else run("Pushing", JobKind.GitPush, { git.push(dir) }) { vm.toast(it) } }, leading = Icons.Rounded.North)
                                }
                                BloomChip("Fetch", false, { run("Fetching", JobKind.GitFetch, { git.fetch(dir) }) { vm.toast(it) } }, leading = Icons.Rounded.Sync)
                                BloomChip("History", false, { run("Loading", block = { git.log(dir) }) { commits = it; sheet = "log" } }, leading = Icons.Rounded.History)
                            }
                        }
                    }
                    if (!ready) item(key = "connect") {
                        SettingsCard {
                            val missing = listOfNotNull(
                                if (st.hasRemote) null else "repository",
                                if (hasToken) null else "token",
                                if (identityOk) null else "name and email",
                            )
                            SettingsRow(Icons.Rounded.Key, "Connect GitHub", "Needs " + missing.joinToString(", "), onClick = { sheet = "setup" })
                        }
                    }
                    if (st.merging) item(key = "merge") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(BloomShape.cardLarge).background(Bloom.colors.field).hairline(BloomShape.cardLarge).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Merge in progress", style = MaterialTheme.typography.titleMedium)
                            Text("Commit to finish the merge, or abort to go back to your last commit.", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
                            BloomButton("Abort merge", { run("Aborting", block = { git.abortMerge(dir) }) { vm.toast("Merge aborted"); vm.refreshTree() } }, Modifier.fillMaxWidth(), Icons.Rounded.Close, secondary = true, enabled = working == null)
                        }
                    }
                    item(key = "commit") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            BloomTextField(message, { message = it }, placeholder = "Commit message", singleLine = false)
                            Box(contentAlignment = Alignment.Center) {
                            BloomButton("Commit", {
                                if (message.isBlank()) vm.toast("Write a commit message")
                                else run("Committing", JobKind.GitCommit, { if (staged.isEmpty() && !st.merging) git.stageAll(dir); git.commit(dir, message.trim()) }, newCommit = true, ok = { vm.toast("Committed $it"); message = ""; burst++ })
                            }, Modifier.fillMaxWidth(), Icons.Rounded.Check, enabled = (st.changes.isNotEmpty() || st.merging) && working == null)
                            if (newUi) com.bloomcode.ide.ui.components.BloomBurst(burst, Modifier.matchParentSize())
                            }
                            BloomButton("Commit & push", {
                                if (!ready) sheet = "setup"
                                else if (working == null) {
                                    val m = message
                                    scope.launch { vm.saveAllBlocking(); run("Pushing", JobKind.GitPush, { commitAndPush(git, dir, m) }, newCommit = st.changes.isNotEmpty() || st.merging, ok = { vm.toast(it); message = ""; vm.refreshTree() }) }
                                }
                            }, Modifier.fillMaxWidth(), Icons.Rounded.North, secondary = true, enabled = working == null)
                        }
                    }
                    if (newUi && st.changes.isNotEmpty()) item(key = "bar") { com.bloomcode.ide.ui.components.ChangeBar(st.changes) }
                    if (st.changes.isEmpty() && !st.merging) item(key = "clean") {
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            BloomSpot(BloomMood.Hop, size = 96.dp)
                            Text("Nothing to commit. All clean!", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
                        }
                    }
                    if (st.changes.isNotEmpty()) item(key = "discard-all") {
                        TextButton({ discardAll = true }, Modifier.padding(horizontal = 8.dp)) {
                            Icon(Icons.Rounded.DeleteForever, null, tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(8.dp))
                            Text("Discard all changes (${st.changes.size})", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (staged.isNotEmpty()) {
                        item(key = "h-staged") { ChangeHeader("Staged (${staged.size})", "Unstage all") { run("Updating", block = { git.unstage(dir, staged.map { it.path }) }) {} } }
                        items(staged, key = { "s:" + it.path }) { ch -> ChangeRow(ch, { run("Diff", block = { git.diff(dir, ch) }) { diffText = ch.path to it.ifBlank { "(no textual changes)" } } }, { run("Updating", block = { git.unstage(dir, listOf(ch.path)) }) {} }, null) }
                    }
                    if (unstaged.isNotEmpty()) {
                        item(key = "h-changes") { ChangeHeader("Changes (${unstaged.size})", "Stage all") { run("Staging", block = { git.stageAll(dir) }) {} } }
                        items(unstaged, key = { "u:" + it.path }) { ch -> ChangeRow(ch, { run("Diff", block = { git.diff(dir, ch) }) { diffText = ch.path to it.ifBlank { "(no textual changes)" } } }, { run("Updating", block = { git.stage(dir, listOf(ch.path)) }) {} }, { discard = ch }) }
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
                        trailing = if (!b.current && !b.remote) ({ BloomIconButton(Icons.Rounded.Delete, "Delete ${b.name}", { sheet = null; run("Deleting", block = { git.deleteBranch(dir, b.name) }) {} }, filled = false, tint = MaterialTheme.colorScheme.error) }) else null)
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
            message = "Fine-grained token with Contents: read and write. Stored encrypted on this phone.")
        "remote" -> InputDialog("Remote URL (origin)", status?.remoteUrl.orEmpty(), "Save", { u -> sheet = null; run("Saving", block = { git.setRemote(dir, u) }) {} }, { sheet = null }, placeholder = "https://github.com/user/repo.git", validate = { if (!it.startsWith("https://")) "Use an https:// URL" else null })
        "setup" -> GitSetupSheet(vm, dir, { sheet = null }) { hasToken = vm.c.secrets.gitToken() != null; refresh() }
        "identity" -> IdentitySheet(vm) { sheet = null }
        "clone" -> CloneDialog(vm) { sheet = null }
        "more" -> BloomSheet({ sheet = null }) {
            Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
                if (isRepo) SettingsRow(Icons.Rounded.Link, "Remote", status?.remoteUrl ?: "Not set", onClick = { sheet = "remote" })
                SettingsRow(Icons.Rounded.Tune, "GitHub setup", "Repository, token, name, email", onClick = { sheet = "setup" })
                SettingsRow(Icons.Rounded.Key, "GitHub token", if (hasToken) "Saved, encrypted" else "Not set", onClick = { sheet = "token" },
                    trailing = if (hasToken) ({ TextButton({ vm.c.secrets.setGitToken(null); hasToken = false; sheet = null }) { Text("Remove", color = MaterialTheme.colorScheme.error) } }) else null)
                SettingsRow(Icons.Rounded.Person, "Commit identity", null, onClick = { sheet = "identity" })
                if (status?.changes?.isNotEmpty() == true) SettingsRow(Icons.Rounded.DeleteForever, "Discard all changes", "Restore the last commit and delete new files", onClick = { sheet = null; discardAll = true }, destructive = true)
                SettingsRow(Icons.Rounded.CloudDownload, "Clone a repository", null, onClick = { sheet = "clone" })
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
    if (discardAll) ConfirmDialog("Discard all changes?", "All ${status?.changes?.size ?: 0} changed files go back to the last commit, and new untracked files are deleted (files in .gitignore are kept). Staged changes are lost too. This cannot be undone.", "Discard all", { discardAll = false; run("Discarding", block = { git.discardAll(dir) }) { vm.refreshTree(); vm.toast("Back to the last commit") } }, { discardAll = false }, destructive = true)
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

@Composable
private fun NoProject(vm: IdeViewModel, bottomInset: Dp, onClone: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        BloomTopBar("Git", subtitle = vm.busy, actions = { BloomIconButton(Icons.Rounded.CloudDownload, "Clone", onClone) })
        if (vm.projects.isEmpty()) {
            EmptyState(Icons.Rounded.AccountTree, "No projects", "Clone a repository to start.", actionLabel = "Clone repository", onAction = onClone, mood = BloomMood.Present)
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomInset + 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { BloomButton("Clone repository", onClone, Modifier.fillMaxWidth(), Icons.Rounded.CloudDownload) }
                item { Text("Open a project", Modifier.padding(start = 8.dp, top = 12.dp), style = MaterialTheme.typography.labelLarge, color = Bloom.colors.muted) }
                items(vm.projects, key = { it.id }) { p ->
                    Row(Modifier.fillMaxWidth().clip(BloomShape.tile).background(Bloom.colors.tile).hairline(BloomShape.tile).clickable { vm.openProject(p) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary)
                        Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangeHeader(title: String, action: String, onAction: () -> Unit) {
    val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Bloom.colors.muted)
        if (newUi) BloomChip(action, true, onAction) else TextButton(onAction) { Text(action) }
    }
}

@Composable
private fun ChangeRow(ch: FileChange, onDiff: () -> Unit, onToggle: () -> Unit, onDiscard: (() -> Unit)?) {
    val name = ch.path.substringAfterLast('/')
    val folder = ch.path.substringBeforeLast('/', "")
    val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val tone = if (ch.staged) Bloom.colors.success else Bloom.colors.warning
    val shape = if (newUi) BloomShape.cardLarge else BloomShape.tile
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).then(if (newUi) Modifier.pressBounce(src, 0.97f) else Modifier).clip(shape).background(Bloom.colors.tile).hairline(shape).clickable(src, androidx.compose.material3.ripple(), onClick = onDiff).padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            when (ch.kind) { ChangeKind.Added -> "A"; ChangeKind.Modified -> "M"; ChangeKind.Removed -> "D"; ChangeKind.Untracked -> "U"; ChangeKind.Conflict -> "!"; ChangeKind.Missing -> "D" },
            color = tone, fontFamily = FontFamily.Monospace,
            modifier = if (newUi) Modifier.clip(BloomShape.pill).background(tone.copy(alpha = 0.16f)).padding(horizontal = 11.dp, vertical = 7.dp) else Modifier,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (folder.isNotEmpty()) Text(folder, style = MaterialTheme.typography.labelSmall, color = Bloom.colors.muted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        BloomIconButton(if (ch.staged) Icons.Rounded.RemoveCircleOutline else Icons.Rounded.AddCircleOutline, if (ch.staged) "Unstage" else "Stage", onToggle, filled = false)
        if (onDiscard != null) BloomIconButton(Icons.Rounded.Undo, "Discard", onDiscard, filled = false)
    }
}
