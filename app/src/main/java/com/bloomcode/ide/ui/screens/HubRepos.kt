@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.bloomcode.ide.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bloomcode.ide.hub.Entry
import com.bloomcode.ide.hub.HubViewModel
import com.bloomcode.ide.hub.RepoViewModel
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom

@Composable
fun ReposSection(hub: HubViewModel, vm: IdeViewModel, inset: Dp, onOpenCode: () -> Unit, rv: RepoViewModel = viewModel()) {
    if (!hub.loggedIn) { EmptyState(Icons.Rounded.Lock, "Sign in first", "Open the GitHub tab and sign in to browse your repositories.", Modifier.padding(bottom = inset), mood = com.bloomcode.ide.ui.components.BloomMood.Wave); return }
    LaunchedEffect(hub.loggedIn, hub.login) { if (rv.repos.isEmpty()) rv.loadRepos() }
    // Edits in the editor only reach disk when saved. Save open remote drafts so they show up as changes here.
    LaunchedEffect(Unit) { saveRemoteDrafts(vm); rv.refreshChanges() }
    var showCommit by remember { mutableStateOf(false) }
    var newFile by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Entry?>(null) }
    var deleting by remember { mutableStateOf<Entry?>(null) }
    val repo = rv.repo
    BackHandlerIf(repo != null) { if (rv.path.isNotEmpty()) rv.up() else rv.closeRepo() }

    Column(Modifier.fillMaxSize()) {
        if (repo == null) {
            var filter by remember { mutableStateOf("") }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BloomTextField(filter, { filter = it }, Modifier.weight(1f), placeholder = "Filter repositories", leading = Icons.Rounded.Search)
                BloomIconButton(Icons.Rounded.Refresh, "Refresh", { rv.loadRepos() })
            }
            rv.error?.let { Text(it, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            if (rv.loading && rv.repos.isEmpty()) LoadingState()
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = inset + 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(rv.repos.filter { it.fullName.contains(filter, true) }, key = { it.fullName }) { r ->
                    SettingsCard {
                        SettingsRow(if (r.isPrivate) Icons.Rounded.Lock else Icons.Rounded.Folder, r.fullName, r.description.ifEmpty { "Default branch ${r.defaultBranch}" }, onClick = { rv.openRepo(r) })
                    }
                }
            }
        } else {
            Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BloomIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", { if (rv.path.isNotEmpty()) rv.up() else rv.closeRepo() })
                Column(Modifier.weight(1f)) {
                    Text(repo.fullName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("/" + rv.path, style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BloomIconButton(Icons.Rounded.NoteAdd, "New file", { newFile = true })
                BloomIconButton(Icons.Rounded.Check, "Commit (${rv.changes.size})", { showCommit = true }, enabled = rv.changes.isNotEmpty())
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rv.branches.forEach { b -> BloomChip(b, b == rv.branch, { rv.switchBranch(b) }, leading = Icons.Rounded.AccountTree) }
            }
            rv.error?.let { Text(it, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            val queued = rv.queuedCount
            if (queued > 0) Text("$queued commit${if (queued == 1) "" else "s"} waiting for a connection (Hub settings > Offline commit queue).", Modifier.padding(horizontal = 24.dp, vertical = 4.dp), color = Bloom.colors.muted, style = MaterialTheme.typography.bodySmall)
            if (rv.loading && rv.entries.isEmpty()) LoadingState()
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = inset + 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(rv.entries, key = { it.path }) { e ->
                    val changed = rv.changes.any { it.path == e.path }
                    SettingsCard {
                        SettingsRow(
                            if (e.isDir) Icons.Rounded.Folder else Icons.Rounded.Description, e.name,
                            if (e.isDir) "Folder" else (e.size / 1024).toString() + " KB" + if (changed) " · edited" else "",
                            onClick = { if (e.isDir) rv.loadDir(e.path) else rv.openFile(e.path, 0) { f, label, text, line -> if (vm.openExternal(f, label, text, line)) onOpenCode() } },
                            trailing = if (e.isDir) null else ({
                                Row {
                                    BloomIconButton(Icons.Rounded.DriveFileRenameOutline, "Rename", { renaming = e }, filled = false, size = 36.dp)
                                    BloomIconButton(Icons.Rounded.Delete, "Delete", { deleting = e }, filled = false, size = 36.dp, tint = MaterialTheme.colorScheme.error)
                                }
                            }),
                        )
                    }
                }
            }
        }
    }

    if (newFile) InputDialog("New file", "", "Add", { p -> newFile = false; rv.newFile(p); rv.openFile(p.trim('/'), 0) { f, label, text, line -> if (vm.openExternal(f, label, text, line)) onOpenCode() } }, { newFile = false }, placeholder = "path/to/file.js", message = "Created as a draft; it reaches GitHub when you commit.")
    renaming?.let { e -> InputDialog("Rename", e.path, "Rename", { p -> renaming = null; rv.renameFile(e, p) }, { renaming = null }, placeholder = "new/path.js") }
    deleting?.let { e -> ConfirmDialog("Delete ${e.name}?", "It is removed on GitHub when you commit.", "Delete", { deleting = null; rv.deleteFile(e) }, { deleting = null }, destructive = true) }
    if (showCommit && repo != null) CommitSheet(rv, vm, repo.defaultBranch) { showCommit = false }

    rv.blocked?.let { b ->
        SecretGuardDialog(b.findings, onIgnore = { rv.addToGitignore(it) }, onUnstage = { rv.toggle(it); rv.blocked = null }, onAnyway = { rv.blocked = null; showCommit = true; rv.commitAnyway() }, onDismiss = { rv.blocked = null })
    }
}

@Composable
private fun BackHandlerIf(enabled: Boolean, onBack: () -> Unit) = androidx.activity.compose.BackHandler(enabled, onBack)

@Composable
private fun CommitSheet(rv: RepoViewModel, vm: IdeViewModel, defaultBranch: String, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var target by remember { mutableStateOf(rv.branch) }
    var newBranch by remember { mutableStateOf(false) }
    var branchName by remember { mutableStateOf("bloomcode-edit") }
    BloomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Commit to GitHub", style = MaterialTheme.typography.titleLarge)
            rv.changes.forEach { d ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(d.path !in rv.deselected, { rv.toggle(d.path) })
                    Text(d.path, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Tag(when (d.op) { "new" -> "new"; "delete" -> "delete"; else -> "edit" })
                    BloomIconButton(Icons.Rounded.Close, "Discard draft", { rv.discard(d) }, filled = false, size = 32.dp)
                }
            }
            BloomTextField(message, { message = it }, placeholder = "Commit message", singleLine = false)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rv.branches.forEach { b -> BloomChip(b, b == target, { target = b }, leading = Icons.Rounded.AccountTree) }
            }
            SwitchRow(Icons.Rounded.AccountTree, "New branch and open a pull request", "Branch is created from $target", newBranch, { newBranch = it })
            if (newBranch) BloomTextField(branchName, { branchName = it }, placeholder = "Branch name")
            rv.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            rv.commitResult?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) }
            BloomButton(if (rv.committing) "Committing…" else "Commit", {
                rv.rememberCommit(message, target, if (newBranch) branchName.trim() else null, newBranch)
                scope.launch {
                    saveRemoteDrafts(vm)   // the editor text must be on disk before it is read for the commit
                    rv.commit(message, target, if (newBranch) branchName.trim() else null, newBranch, false)
                }
            }, Modifier.fillMaxWidth(), Icons.Rounded.Check, enabled = !rv.committing && rv.changes.any { it.path !in rv.deselected })
        }
    }
}

/** Writes every modified editor tab that belongs to a remote GitHub draft to disk (local project files are left alone). */
private suspend fun saveRemoteDrafts(vm: IdeViewModel) {
    val drafts = vm.c.remoteDrafts
    vm.tabs.filter { it.dirty && drafts.isDraftPath(it.file) }.forEach { vm.saveNow(it, announce = false) }
}
