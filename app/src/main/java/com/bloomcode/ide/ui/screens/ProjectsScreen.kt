package com.bloomcode.ide.ui.screens

import com.bloomcode.ide.ui.components.hairline
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.data.Project
import com.bloomcode.ide.data.Templates
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.BloomShape
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ProjectsScreen(vm: IdeViewModel, bottomInset: androidx.compose.ui.unit.Dp, onOpenForge: () -> Unit = {}, onOpened: () -> Unit) {
    var showNew by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var showClone by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Project?>(null) }
    var renameFor by remember { mutableStateOf<Project?>(null) }
    var deleteFor by remember { mutableStateOf<Project?>(null) }
    var exportFor by remember { mutableStateOf<Project?>(null) }

    val zipIn = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importZip(uri, (uri.lastPathSegment ?: "project").substringAfterLast('/').substringAfterLast(':').removeSuffix(".zip").ifBlank { "project" })
    }
    val folderIn = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) vm.importFolder(uri) }
    val zipOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> val p = exportFor; if (uri != null && p != null) vm.exportZip(p, uri); exportFor = null }
    val folderOut = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> val p = exportFor; if (uri != null && p != null) vm.exportFolder(p, uri); exportFor = null }
    var exportChoice by remember { mutableStateOf<Project?>(null) }

    Column(Modifier.fillMaxSize()) {
        BloomTopBar("Projects", subtitle = vm.busy ?: vm.current?.let { "Open: ${it.name}" }, actions = {
            BloomIconButton(Icons.Rounded.CloudDownload, "Clone from GitHub", { showClone = true })
            BloomIconButton(Icons.Rounded.FileDownload, "Import", { showImport = true })
            BloomIconButton(Icons.Rounded.Add, "New project", { showNew = true })
        })
        // Mode switch and search share one row: the search icon sits at the right and opens sideways, so there is no empty strip.
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // While the search is open the mode switch slides up and away, so the field gets the whole row.
            AnimatedVisibility(
                !searchOpen,
                enter = fadeIn() + expandHorizontally() + slideInVertically { -it }, exit = fadeOut() + shrinkHorizontally() + slideOutVertically { -it },
            ) { ModeSwitch(false, { onOpenForge() }) }
            if (vm.projects.size > 3) ExpandingSearch(query, { query = it }, "Search projects", Modifier.weight(1f), onOpenChange = { searchOpen = it })
        }
        val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
        val now = if (newUi && query.isBlank()) vm.projects.firstOrNull { it.id == vm.current?.id } else null
        when {
            !vm.projectsLoaded -> LoadingState()
            vm.projects.isEmpty() -> EmptyState(Icons.Rounded.FolderOpen, "No projects", "Create one, import a ZIP, or clone from GitHub.", actionLabel = "New project", onAction = { showNew = true }, mood = BloomMood.Wave)
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomInset + 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (now != null) item(key = "now") { NowCard(vm, now, { vm.openProject(now); onOpened() }, { menuFor = now }) }
                items(vm.projects.filter { it.id != now?.id && (vm.projects.size <= 3 || it.name.contains(query.trim(), ignoreCase = true)) }, key = { it.id }) { p ->
                    val isCurrent = vm.current?.id == p.id
                    val src = remember { MutableInteractionSource() }
                    Row(
                        Modifier.fillMaxWidth().then(if (newUi) Modifier.revealOnAppear(p.id) else Modifier).pressBounce(src, 0.97f).clip(BloomShape.card).background(Bloom.colors.tile).hairline(BloomShape.card)
                            .combinedClickable(src, androidx.compose.material3.ripple(), onLongClick = { menuFor = p }) { vm.openProject(p); onOpened() }.padding(start = 18.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (newUi) {
                            val accent = com.bloomcode.ide.ui.theme.Accents[1 + p.name.hashCode().mod(com.bloomcode.ide.ui.theme.Accents.size - 1)]
                            val tone = if (com.bloomcode.ide.ui.theme.LocalIsDark.current) accent.dark else accent.light
                            Box(Modifier.size(56.dp).clip(BloomShape.card).background(tone.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                                Text(p.name.take(1).uppercase(), style = MaterialTheme.typography.headlineSmall, color = tone)
                            }
                            Spacer(Modifier.width(14.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Spacer(Modifier.height(2.dp))
                            Text("${if (p.template == com.bloomcode.ide.forge.ForgeBridge.TEMPLATE) "BotForge" else Templates.byId(p.template).title} · ${if (newUi) ago(p.lastOpened) else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(p.lastOpened))}", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
                        }
                        if (isCurrent) Tag("open")
                        BloomIconButton(Icons.Rounded.MoreVert, "Project options", { menuFor = p }, filled = false)
                    }
                }
            }
        }
    }

    if (showClone) CloneDialog(vm) { showClone = false }
    if (showNew) NewProjectSheet(vm, onDismiss = { showNew = false }, onCreated = { showNew = false; onOpened() })
    if (showImport) BloomSheet({ showImport = false }) {
        Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            SettingsRow(Icons.Rounded.FolderZip, "Import a ZIP", null, onClick = { showImport = false; zipIn.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) })
            SettingsRow(Icons.Rounded.Folder, "Import a folder", null, onClick = { showImport = false; folderIn.launch(null) })
            SettingsRow(Icons.Rounded.CloudDownload, "Clone from GitHub", null, onClick = { showImport = false; showClone = true })
        }
    }
    menuFor?.let { p ->
        BloomSheet({ menuFor = null }) {
            Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
                Text(p.name, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
                SettingsRow(Icons.Rounded.Edit, "Rename", onClick = { menuFor = null; renameFor = p })
                SettingsRow(Icons.Rounded.IosShare, "Export", "ZIP or folder", onClick = { menuFor = null; exportChoice = p })
                SettingsRow(Icons.Rounded.Delete, "Delete", null, onClick = { menuFor = null; deleteFor = p }, destructive = true)
            }
        }
    }
    exportChoice?.let { p ->
        BloomSheet({ exportChoice = null }) {
            Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
                SettingsRow(Icons.Rounded.FolderZip, "Export as ZIP", "node_modules is skipped", onClick = { exportFor = p; exportChoice = null; zipOut.launch("${p.name}.zip") })
                SettingsRow(Icons.Rounded.Folder, "Export to a folder", "Copies files into a folder you choose", onClick = { exportFor = p; exportChoice = null; folderOut.launch(null) })
            }
        }
    }
    renameFor?.let { p -> InputDialog("Rename project", p.name, "Rename", { vm.renameProject(p, it); renameFor = null }, { renameFor = null }, validate = { n -> runCatching { vm.c.projects.validateName(n) }.exceptionOrNull()?.message }) }
    deleteFor?.let { p -> ConfirmDialog("Delete \"${p.name}\"?", "This permanently deletes the project's files and its saved environment variables.", "Delete", { vm.deleteProject(p); deleteFor = null }, { deleteFor = null }, destructive = true) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewProjectSheet(vm: IdeViewModel, onDismiss: () -> Unit, onCreated: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var template by remember { mutableStateOf("node") }
    var error by remember { mutableStateOf<String?>(null) }
    BloomSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("New project", style = MaterialTheme.typography.titleLarge)
            BloomTextField(name, { name = it; error = null }, placeholder = "Project name", error = error != null)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
            Text("Template", style = MaterialTheme.typography.labelLarge, color = Bloom.colors.muted)
            Column(Modifier.heightIn(max = 280.dp).verticalScrollCompat(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Templates.all.forEach { t ->
                    val sel = t.id == template
                    Row(
                        Modifier.fillMaxWidth().clip(BloomShape.tile).background(if (sel) MaterialTheme.colorScheme.primaryContainer else Bloom.colors.field).clickable { template = t.id }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t.title, style = MaterialTheme.typography.titleSmall)
                            Text(t.description, style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
                        }
                        if (sel) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            BloomButton("Create", {
                val e = runCatching { vm.c.projects.validateName(name.trim()) }.exceptionOrNull()?.message
                if (e != null) error = e else vm.createProject(name.trim(), template) { onCreated() }
            }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add)
        }
    }
}

@Composable
private fun Modifier.verticalScrollCompat(): Modifier = this.then(Modifier.verticalScroll(rememberScrollState()))
