@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.bloomcode.ide.ui

import com.bloomcode.ide.ui.components.hairline
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.data.TreeRow
import com.bloomcode.ide.editor.Language
import com.bloomcode.ide.editor.RunSupport
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.*
import java.io.File

private sealed interface FileDialog {
    class NewFile(val parent: File) : FileDialog
    class NewFolder(val parent: File) : FileDialog
    class Rename(val target: File) : FileDialog
    class Move(val target: File) : FileDialog
    class Delete(val target: File) : FileDialog
    class ExtractTo(val target: File) : FileDialog
    class CopyTo(val target: File) : FileDialog
    class Info(val target: File) : FileDialog
}

@Composable
fun CodeScreen(vm: IdeViewModel, bottomInset: androidx.compose.ui.unit.Dp, onRun: (OpenFile) -> Unit, onPreview: (OpenFile) -> Unit, onRunSite: () -> Unit, onOpenProjects: () -> Unit) {
    val settings by vm.settings.collectAsState()
    val project = vm.current
    var showExplorer by remember { mutableStateOf(false) }
    var showLanguages by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var showAi by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val imeVisible = WindowInsets.isImeVisible
    val of = vm.activeFile

    if (project == null) {
        Column(Modifier.fillMaxSize()) {
            BloomTopBar("Code")
            com.bloomcode.ide.ui.components.ProjectPicker(vm)
            EmptyState(Icons.Rounded.Code, "No project open", "Open or create a project to start editing.", Modifier.weight(1f), "Go to projects", onOpenProjects, BloomMood.Present)
        }
        return
    }

    LaunchedEffect(project.id) { vm.refreshTree() }
    val importOpen = com.bloomcode.ide.ai.HandoffBus.openRequested
    LaunchedEffect(importOpen) { if (importOpen) showAi = true }
    if (showAi) com.bloomcode.ide.ai.AiScreen(vm, { showAi = false })

    Column(Modifier.fillMaxSize().imePadding()) {
        BloomTopBar(
            title = of?.name ?: project.name,
            subtitle = if (of != null) project.name else "${vm.tabs.size} open files",
            actions = {
                BloomIconButton(Icons.Rounded.AutoAwesome, "Code with AI", { showAi = true })
                if (of != null) {
                    BloomIconButton(Icons.Rounded.Undo, "Undo", { vm.undo(of) }, enabled = of.undo.canUndo)
                    BloomIconButton(Icons.Rounded.Redo, "Redo", { vm.redo(of) }, enabled = of.undo.canRedo)
                    BloomIconButton(Icons.Rounded.Search, "Find and replace", { if (vm.find.visible) vm.closeFind() else vm.openFind() })
                }
                if (of != null) BloomIconButton(Icons.Rounded.FolderOpen, "Files", { vm.refreshTree(); showExplorer = true })
                if (of != null) BloomIconButton(Icons.Rounded.MoreVert, "More", { showMore = true })
            },
        )
        if (!imeVisible) com.bloomcode.ide.ui.components.ProjectPicker(vm)
        TabsRow(vm, onAdd = { vm.refreshTree(); showExplorer = true })
        if (of != null && !imeVisible && of.language.run == RunSupport.Node && com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW) {
            com.bloomcode.ide.ui.components.BloomButton("Run in terminal", { onRun(of) }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), Icons.Rounded.PlayArrow)
        }
        if (of != null && !imeVisible && (of.language == com.bloomcode.ide.editor.Language.HTML || of.language == com.bloomcode.ide.editor.Language.CSS)) {
            com.bloomcode.ide.ui.components.BloomButton("Run website", { onRunSite() }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), Icons.Rounded.PlayArrow)
        }
        AnimatedVisibility(vm.find.visible && of != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) { FindBar(vm) }
        if (of != null) com.bloomcode.ide.ui.screens.TodoIssueBar(of, vm)

        val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
        val card = RoundedCornerShape(20.dp)
        Box(Modifier.weight(1f).fillMaxWidth().then(if (newUi && of != null) Modifier.padding(horizontal = 8.dp).clip(card).hairline(card) else Modifier)) {
            if (of == null) {
                Explorer(vm, onOpen = { vm.openFile(it) })
            } else {
                key(of) { CodeEditor(of, vm, settings, focus) }
            }
        }
        if (of != null) {
            StatusRow(of, settings.wordWrap, onLanguage = { showLanguages = true })
            AnimatedVisibility(imeVisible) {
                Column {
                    SuggestionStrip(of, vm)
                    if (settings.symbolBar) SymbolBar(of, vm, settings)
                }
            }
        }
        if (!imeVisible) Spacer(Modifier.height(bottomInset))
    }

    // unsaved dialogs
    vm.closePrompt?.let { UnsavedDialog(it.name, { vm.resolveClose(true) }, { vm.resolveClose(false) }, { vm.resolveClose(null) }) }
    vm.unsavedPrompt?.let { p ->
        ConfirmDialog("Unsaved changes", "${p.title}: some open files have unsaved changes.", "Save all", { vm.resolveUnsaved(true) }, { vm.resolveUnsaved(null) },
            extra = { TextButton(onClick = { vm.resolveUnsaved(false) }) { Text("Discard changes", color = MaterialTheme.colorScheme.error) } })
    }

    if (showExplorer) Explorer(vm, onDismiss = { showExplorer = false }, onOpen = { vm.openFile(it); showExplorer = false })
    if (showLanguages && of != null) LanguageSheet(of, vm) { showLanguages = false }
    if (showMore && of != null) {
        BloomSheet(onDismiss = { showMore = false }) {
            Column(Modifier.padding(bottom = 24.dp)) {
                val lang = of.language
                if (lang.run == RunSupport.Node) SheetItem(Icons.Rounded.PlayArrow, "Run with Node", "Saves, then runs ${of.name} in the terminal") { showMore = false; onRun(of) }
                if (lang.run == RunSupport.Preview) SheetItem(Icons.Rounded.Public, "Preview", "Open ${of.name} in the in-app preview") { showMore = false; onPreview(of) }
                if (lang == com.bloomcode.ide.editor.Language.HTML || lang == com.bloomcode.ide.editor.Language.CSS || lang == com.bloomcode.ide.editor.Language.JAVASCRIPT) SheetItem(Icons.Rounded.Web, "Run whole website", "Saves all files, then starts at index.html") { showMore = false; onRunSite() }
                SheetItem(Icons.Rounded.Save, "Save", if (of.dirty) "Write changes to ${of.name}" else "No changes") { showMore = false; vm.save(of) }
                SheetItem(Icons.Rounded.SaveAs, "Save all", "${vm.tabs.count { it.dirty }} unsaved") { showMore = false; vm.saveAll() }
                SheetItem(Icons.Rounded.FormatAlignLeft, "Format", "Re-indent and trim whitespace (no semantic changes)") { showMore = false; vm.format(of) }
                SheetItem(Icons.Rounded.FindReplace, "Find and replace", null) { showMore = false; vm.openFind(true) }
                SheetItem(Icons.Rounded.Translate, "Language: ${lang.label}", lang.capabilityLine()) { showMore = false; showLanguages = true }
                val appCtx = LocalContext.current
                val gptHere = remember { ChatGptFix.installed(appCtx) }
                SheetItem(
                    Icons.Rounded.AutoAwesome, "Fix with ChatGPT",
                    if (gptHere) "Sends ${of.name} to ChatGPT as an attachment with a fix prompt" else "ChatGPT app not found: copies the code and prompt to paste",
                    leading = { ChatGptLogo() },
                ) {
                    showMore = false
                    if (ChatGptFix.send(appCtx, of.name, of.value.text) == ChatGptFix.Outcome.Copied) vm.toast("Code and prompt copied. Paste them into the ChatGPT message box.")
                }
                SheetItem(Icons.Rounded.ContentCopy, "Copy code and prompt", "For when the ChatGPT attachment limit is full") {
                    showMore = false
                    ChatGptFix.copy(appCtx, of.name, of.value.text); ChatGptFix.open(appCtx)
                    vm.toast("Copied. Paste it into the ChatGPT message box.")
                }
            }
        }
    }
}

@Composable
private fun ChatGptLogo() {
    val ctx = LocalContext.current
    val bmp = remember { ChatGptFix.icon(ctx)?.toBitmap(96, 96)?.asImageBitmap() }
    if (bmp != null) androidx.compose.foundation.Image(bmp, "ChatGPT", Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)))
    else com.bloomcode.ide.ui.components.BrandLogo("chatgpt", Modifier.size(24.dp))
}

@Composable
fun SheetItem(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String?, enabled: Boolean = true, destructive: Boolean = false, leading: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        if (leading != null) Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { leading() }
        else Icon(icon, null, tint = if (enabled) tint else Bloom.colors.placeholder)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) tint else Bloom.colors.placeholder)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
        }
    }
}

@Composable
private fun TabsRow(vm: IdeViewModel, onAdd: () -> Unit) {
    if (vm.tabs.isEmpty()) return
    val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        vm.tabs.forEachIndexed { i, t ->
            val selected = i == vm.active
            val bg by animateColorAsState(if (!selected) Bloom.colors.field else if (newUi) Bloom.colors.tileHigh else MaterialTheme.colorScheme.onSurface, tween(200), label = "tab")
            val fg by animateColorAsState(if (selected && !newUi) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface, tween(200), label = "tabfg")
            val interaction = remember { MutableInteractionSource() }
            Row(
                Modifier.pressBounce(interaction, 0.94f).clip(BloomShape.pill).background(bg).hairline(BloomShape.pill).clickable(interaction, ripple()) { vm.switchTab(i) }.padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t.name, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
                if (t.dirty) Box(Modifier.padding(start = 6.dp).size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.takeIf { !selected } ?: fg))
                Box(Modifier.size(34.dp).clip(CircleShape).clickable { vm.requestClose(i) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, "Close ${t.name}", Modifier.size(16.dp), tint = fg.copy(alpha = 0.8f))
                }
            }
        }
    }
    // Open another file. Up to MAX_OPEN_FILES tabs at once.
    val full = vm.tabs.size >= MAX_OPEN_FILES
    Spacer(Modifier.width(8.dp))
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(Bloom.colors.field).hairline(CircleShape)
            .clickable { if (full) vm.toast("You can have up to $MAX_OPEN_FILES files open at once. Close one to open another.") else onAdd() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Add, "Open another file", Modifier.size(18.dp), tint = if (full) Bloom.colors.placeholder else MaterialTheme.colorScheme.onSurface)
    }
    }
}

@Composable
private fun StatusRow(of: OpenFile, wrap: Boolean, onLanguage: () -> Unit) {
    val v = of.value
    val (line, col) = remember(v.selection.start, of.rev) {
        val t = v.text; val p = v.selection.start.coerceIn(0, t.length)
        var ln = 1; for (i in 0 until p) if (t[i] == '\n') ln++
        ln to (p - (t.lastIndexOf('\n', p - 1) + 1) + 1)
    }
    val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
    Row(Modifier.fillMaxWidth().then(if (newUi) Modifier.padding(horizontal = 8.dp, vertical = 6.dp).clip(BloomShape.pill).background(Bloom.colors.field).hairline(BloomShape.pill) else Modifier)
        .padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Ln $line, Col $col", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
        Spacer(Modifier.width(12.dp))
        AnimatedContent(of.dirty, transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) }, label = "saved") { d ->
            val tone = if (d) Bloom.colors.warning else Bloom.colors.success
            Text(if (d) "● Unsaved" else "✓ Saved", (if (newUi) Modifier.clip(BloomShape.pill).background(tone.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 2.dp) else Modifier), style = MaterialTheme.typography.labelMedium, color = tone)
        }
        Spacer(Modifier.weight(1f))
        if (wrap) Tag("Wrap"); if (wrap) Spacer(Modifier.width(6.dp))
        Row(Modifier.clip(BloomShape.pill).clickable(onClick = onLanguage).padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(of.language.label, style = MaterialTheme.typography.labelMedium)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(16.dp), tint = Bloom.colors.muted)
        }
    }
}

@Composable
private fun FindBar(vm: IdeViewModel) {
    val f = vm.find
    val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
    val card = RoundedCornerShape(24.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
        .then(if (newUi) Modifier.clip(card).background(MaterialTheme.colorScheme.surfaceContainer).hairline(card).padding(8.dp) else Modifier), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BloomTextField(f.query, { f.query = it; vm.recomputeFind() }, Modifier.weight(1f), placeholder = "Find", leading = Icons.Rounded.Search, error = f.error != null,
                imeAction = androidx.compose.ui.text.input.ImeAction.Search, onImeAction = { vm.findStep(true) })
            Text(if (f.error != null) "Invalid" else if (f.matches.isEmpty()) (if (f.query.isEmpty()) "" else "0") else "${f.index + 1}/${f.matches.size}", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            BloomIconButton(Icons.Rounded.KeyboardArrowUp, "Previous match", { vm.findStep(false) }, size = 36.dp)
            BloomIconButton(Icons.Rounded.KeyboardArrowDown, "Next match", { vm.findStep(true) }, size = 36.dp)
            BloomIconButton(Icons.Rounded.Close, "Close find", { vm.closeFind() }, size = 36.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            BloomChip("Aa", f.caseSensitive, { f.caseSensitive = !f.caseSensitive; vm.recomputeFind() })
            BloomChip(".*", f.regex, { f.regex = !f.regex; vm.recomputeFind() })
            BloomChip("Word", f.wholeWord, { f.wholeWord = !f.wholeWord; vm.recomputeFind() })
            BloomChip("Replace", f.showReplace, { f.showReplace = !f.showReplace })
        }
        AnimatedVisibility(f.showReplace) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BloomTextField(f.replacement, { f.replacement = it }, Modifier.weight(1f), placeholder = "Replace with", leading = Icons.Rounded.FindReplace)
                BloomButton("One", { vm.replaceCurrent() }, enabled = f.matches.isNotEmpty(), secondary = true)
                BloomButton("All", { vm.replaceAll() }, enabled = f.matches.isNotEmpty())
            }
        }
    }
}

@Composable
private fun LanguageSheet(of: OpenFile, vm: IdeViewModel, onDismiss: () -> Unit) {
    BloomSheet(onDismiss) {
        Text("Language", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        LazyColumn(Modifier.heightIn(max = 520.dp).padding(top = 8.dp, bottom = 24.dp)) {
            items(Language.entries.toList()) { l ->
                Row(Modifier.fillMaxWidth().clickable { vm.setLanguage(of, l); onDismiss() }.padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    LangBadge(l, size = 34.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.label, style = MaterialTheme.typography.bodyLarge)
                        Text(l.capabilityLine(), style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                    }
                    if (l == of.language) Icon(Icons.Rounded.Check, "Selected")
                }
            }
        }
    }
}

// ---- explorer ---------------------------------------------------------------------------------------------------

/** The project file list: a bottom sheet when [onDismiss] is given, otherwise drawn in place. */
@Composable
private fun Explorer(vm: IdeViewModel, onDismiss: (() -> Unit)? = null, onOpen: (File) -> Unit) {
    val f = vm.files ?: return
    var dialog by remember { mutableStateOf<FileDialog?>(null) }
    var menuFor by remember { mutableStateOf<TreeRow?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(listOf<File>()) }
    var bulk by remember { mutableStateOf<String?>(null) }
    var dl by remember { mutableStateOf<List<File>>(emptyList()) }
    val saver = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("*/*")) { uri ->
        if (uri != null && dl.isNotEmpty()) vm.download(dl, uri); dl = emptyList()
    }
    fun startDownload(picked0: List<File>) {
        val items = picked0.filter { p -> picked0.none { it != p && p.path.startsWith(it.path + File.separator) } }
        if (items.isEmpty()) return
        dl = items
        saver.launch(if (items.size > 1) (vm.current?.name ?: "files") + ".zip" else if (items[0].isFile) items[0].name else items[0].name + ".zip")
    }
    val settings by vm.settings.collectAsState()
    var query by remember { mutableStateOf("") }
    var addInto by remember { mutableStateOf(f.root) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments(),
    ) { vm.addFiles(it, addInto) }
    fun addFiles(dir: File) { addInto = dir; picker.launch(arrayOf("*/*")) }
    val results by produceState(emptyList<TreeRow>(), query, vm.tree) {
        value = if (query.isBlank()) emptyList() else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { f.search(query.trim()) }
    }

    val list: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(vm.current?.name ?: "Files", style = MaterialTheme.typography.titleLarge, maxLines = 1)
                Text("Project folder", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BloomChip("New file", false, { dialog = FileDialog.NewFile(f.root) }, leading = Icons.Rounded.NoteAdd)
            BloomChip("Folder", false, { dialog = FileDialog.NewFolder(f.root) }, leading = Icons.Rounded.CreateNewFolder)
            BloomChip("Add", false, { addFiles(f.root) }, leading = Icons.Rounded.UploadFile)
            BloomChip("Select", selecting, { selecting = !selecting; picked = emptyList() }, leading = Icons.Rounded.Checklist)
        }
        if (selecting && picked.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                fun done() { picked = emptyList(); selecting = false }
                TextButton({ vm.openFiles(picked.filter { it.isFile }); done(); onDismiss?.invoke() }, enabled = picked.any { it.isFile }) { Text("Open") }
                TextButton({ vm.zip(picked); done() }) { Text("Zip") }
                TextButton({ startDownload(picked); done() }) { Text("Save") }
                TextButton({ bulk = "move" }) { Text("Move") }
                TextButton({ bulk = "delete" }) { Text("Delete (${picked.size})", color = MaterialTheme.colorScheme.error) }
            }
        } else if (selecting && picked.isNotEmpty()) {
            com.bloomcode.ide.ui.components.BloomButton("Open ${picked.size} file${if (picked.size == 1) "" else "s"}", {
                vm.openFiles(picked); picked = emptyList(); selecting = false; onDismiss?.invoke()
            }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        }
        BloomTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), placeholder = "Search files", leading = Icons.Rounded.Search)
        if (vm.tree.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                BloomSpot(BloomMood.Float, size = 110.dp)
                Text("This project is empty", color = Bloom.colors.muted)
            }
        }
        // The search result list starts empty while it computes, so wait a moment before saying nothing matched.
        var settled by remember(query) { mutableStateOf(false) }
        LaunchedEffect(query, results) { settled = false; kotlinx.coroutines.delay(300); settled = true }
        if (settled && vm.tree.isNotEmpty() && query.isNotBlank() && results.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                BloomSpot(BloomMood.Shake, size = 96.dp)
                Text("No files match", color = Bloom.colors.muted)
            }
        }
        LazyColumn((if (onDismiss != null) Modifier.heightIn(max = 560.dp) else Modifier.fillMaxSize()).padding(bottom = 24.dp)) {
            items(if (query.isBlank()) vm.tree else results, key = { it.file.path }) { row ->
                val interaction = remember { MutableInteractionSource() }
                val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
                val active = newUi && !row.isDir && vm.activeFile?.file?.path == row.file.path
                val rowShape = RoundedCornerShape(16.dp)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (newUi) 2.dp else 0.dp).clip(rowShape)
                        .then(if (!newUi) Modifier else Modifier.background(if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Bloom.colors.field).hairline(rowShape))
                        .combinedClickable(onLongClick = { menuFor = row }) { if (row.isDir && !selecting) vm.toggleFolder(row) else if (selecting) picked = if (row.file in picked) picked - row.file else picked + row.file else onOpen(row.file) }
                        .padding(start = (12 + row.depth * 18).dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val dim = if (row.dimmed) 0.5f else 1f
                    if (row.isDir) Icon(modifier = Modifier.size(22.dp).clickable { vm.toggleFolder(row) }, contentDescription = "Expand", tint = MaterialTheme.colorScheme.primary.copy(alpha = dim), imageVector = if (row.expanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder)
                    else FileBadge(row.file.name, 22.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(if (query.isBlank()) row.file.name else f.rel(row.file), Modifier.weight(1f).padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface.copy(alpha = dim)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!row.isDir && vm.tabs.any { it.file.path == row.file.path && it.dirty }) Tag("unsaved")
                    if (selecting && row.file in picked) Icon(Icons.Rounded.CheckCircle, "Selected", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    if (row.isDir) IconButton(onClick = { dialog = FileDialog.NewFile(row.file) }) { Icon(Icons.Rounded.Add, "New file in ${row.file.name}", Modifier.size(20.dp), tint = Bloom.colors.muted) }
                    IconButton(onClick = { menuFor = row }) { Icon(Icons.Rounded.MoreVert, "Actions for ${row.file.name}", Modifier.size(20.dp), tint = Bloom.colors.muted) }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Show hidden (.git, node_modules)", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
                    BloomSwitch(settings.showHiddenFiles, { vm.set(com.bloomcode.ide.data.Keys.showHiddenFiles, it); vm.c.settings = settings.copy(showHiddenFiles = it); vm.refreshTree() })
                }
            }
        }
    }
    if (onDismiss != null) BloomSheet(onDismiss) { list() } else Column(Modifier.fillMaxSize()) { list() }

    // A picked folder already carries its picked children.
    val tops = picked.filter { p -> picked.none { it != p && p.path.startsWith(it.path + File.separator) } }
    fun endBulk() { bulk = null; picked = emptyList(); selecting = false }
    if (bulk == "delete") ConfirmDialog("Delete ${tops.size} items?", "Folders are deleted with everything in them.", "Delete", { tops.forEach(vm::delete); endBulk() }, { bulk = null }, destructive = true)
    if (bulk == "move") BloomSheet({ bulk = null }) {
        LazyColumn(Modifier.heightIn(max = 480.dp).padding(bottom = 24.dp)) {
            items(vm.folders().filter { d -> tops.none { d.path == it.path || d.path.startsWith(it.path + File.separator) } }) { dir ->
                SheetItem(Icons.Rounded.Folder, if (dir == f.root) "Project root" else f.rel(dir), null) { tops.forEach { vm.move(it, dir) }; endBulk() }
            }
        }
    }
    menuFor?.let { row ->
        BloomSheet({ menuFor = null }) {
            Text(row.file.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp), maxLines = 1)
            Column(Modifier.padding(bottom = 24.dp)) {
                if (row.isDir) {
                    SheetItem(Icons.Rounded.NoteAdd, "New file here", null) { menuFor = null; dialog = FileDialog.NewFile(row.file) }
                    SheetItem(Icons.Rounded.UploadFile, "Add files here", "Pick from your phone") { menuFor = null; addFiles(row.file) }
                    SheetItem(Icons.Rounded.CreateNewFolder, "New folder here", null) { menuFor = null; dialog = FileDialog.NewFolder(row.file) }
                }
                if (com.bloomcode.ide.data.Archives.isArchive(row.file)) {
                    SheetItem(Icons.Rounded.Unarchive, "Extract here", "Straight into this folder, no extra folder") { menuFor = null; vm.extract(row.file) }
                    SheetItem(Icons.Rounded.DriveFileMove, "Extract to…", "Pick a folder") { menuFor = null; dialog = FileDialog.ExtractTo(row.file) }
                }
                SheetItem(Icons.Rounded.Archive, "Compress to .zip", if (row.isDir) "Contents go in directly, no root folder" else null) { menuFor = null; vm.compress(row.file) }
                SheetItem(Icons.Rounded.Download, "Download", if (row.isDir) "Save the folder as a .zip" else "Save a copy to your phone") { menuFor = null; startDownload(listOf(row.file)) }
                SheetItem(Icons.Rounded.DriveFileRenameOutline, "Rename", null) { menuFor = null; dialog = FileDialog.Rename(row.file) }
                SheetItem(Icons.Rounded.ContentCopy, "Duplicate", null) { menuFor = null; vm.duplicate(row.file) }
                SheetItem(Icons.Rounded.FileCopy, "Copy to…", null) { menuFor = null; dialog = FileDialog.CopyTo(row.file) }
                SheetItem(Icons.Rounded.DriveFileMove, "Move to…", null) { menuFor = null; dialog = FileDialog.Move(row.file) }
                SheetItem(Icons.Rounded.Info, "Properties", "Size, modified, permissions") { menuFor = null; dialog = FileDialog.Info(row.file) }
                SheetItem(Icons.Rounded.Delete, "Delete", "Cannot be undone", destructive = true) { menuFor = null; dialog = FileDialog.Delete(row.file) }
            }
        }
    }

    when (val d = dialog) {
        is FileDialog.NewFile -> NewFileSheet(
            folder = if (d.parent == f.root) "project root" else f.rel(d.parent),
            onDismiss = { dialog = null },
            onCreateFolder = { vm.createFolder(d.parent, it); dialog = null },
        ) { name, content -> vm.createFile(d.parent, name, content); dialog = null }
        is FileDialog.NewFolder -> InputDialog("New folder", "", "Create", { vm.createFolder(d.parent, it); dialog = null }, { dialog = null }, placeholder = "src")
        is FileDialog.Rename -> InputDialog("Rename", d.target.name, "Rename", { vm.rename(d.target, it); dialog = null }, { dialog = null })
        is FileDialog.Delete -> ConfirmDialog("Delete ${d.target.name}?", if (d.target.isDirectory) "The folder and everything in it will be deleted." else "The file will be deleted.", "Delete", { vm.delete(d.target); dialog = null }, { dialog = null }, destructive = true)
        is FileDialog.Move -> BloomSheet({ dialog = null }) {
            Text("Move ${d.target.name} to", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            LazyColumn(Modifier.heightIn(max = 480.dp).padding(bottom = 24.dp)) {
                items(vm.folders()) { dir ->
                    val label = if (dir == f.root) "Project root" else f.rel(dir)
                    SheetItem(Icons.Rounded.Folder, label, null) { vm.move(d.target, dir); dialog = null }
                }
            }
        }
        is FileDialog.ExtractTo -> BloomSheet({ dialog = null }) {
            Text("Extract ${d.target.name} to", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            LazyColumn(Modifier.heightIn(max = 480.dp).padding(bottom = 24.dp)) {
                items(vm.folders()) { dir ->
                    val label = if (dir == f.root) "Project root" else f.rel(dir)
                    SheetItem(Icons.Rounded.Folder, label, null) { vm.extract(d.target, dir); dialog = null }
                }
            }
        }
        is FileDialog.CopyTo -> BloomSheet({ dialog = null }) {
            Text("Copy ${d.target.name} to", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            LazyColumn(Modifier.heightIn(max = 480.dp).padding(bottom = 24.dp)) {
                items(vm.folders()) { dir ->
                    val label = if (dir == f.root) "Project root" else f.rel(dir)
                    SheetItem(Icons.Rounded.Folder, label, null) { vm.copyTo(d.target, dir); dialog = null }
                }
            }
        }
        is FileDialog.Info -> {
            val info by produceState<com.bloomcode.ide.data.Archives.Info?>(null, d.target) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { vm.fileInfo(d.target) }.getOrNull() }
            }
            var exec by remember(d.target) { mutableStateOf(d.target.canExecute()) }
            BloomSheet({ dialog = null }) {
                Text(d.target.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp), maxLines = 1)
                info?.let { i ->
                    fun size(b: Long) = when { b < 1024 -> "$b B"; b < 1024 * 1024 -> "%.1f KB".format(b / 1024.0); b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / 1048576.0); else -> "%.2f GB".format(b / 1073741824.0) }
                    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        @Composable fun line(k: String, v: String) = Row { Text(k, Modifier.width(110.dp), color = Bloom.colors.muted, style = MaterialTheme.typography.bodyMedium); Text(v, style = MaterialTheme.typography.bodyMedium) }
                        line("Path", i.path)
                        line("Type", if (i.isDir) "Folder" else "File")
                        line("Size", size(i.bytes))
                        if (i.isDir) line("Contains", "${i.files} file(s), ${i.folders} folder(s)")
                        line("Modified", java.text.DateFormat.getDateTimeInstance().format(java.util.Date(i.modified)))
                        line("Permissions", i.perms)
                        if (!i.isDir) Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Executable", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            BloomSwitch(exec, { exec = it; vm.setExecutable(d.target, it) })
                        }
                    }
                }
            }
        }
        null -> {}
    }
}
