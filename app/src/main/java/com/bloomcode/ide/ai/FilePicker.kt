package com.bloomcode.ide.ai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.ui.theme.Bloom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_LISTED = 3000

private class Entry(val rel: String, val name: String, val depth: Int, val dir: Boolean, val files: List<String>)

/** What is ticked, open and typed. Kept outside the UI so shrinking the overlay to its logo loses nothing. */
class PickerState(val root: File, active: String?) {
    var selected by mutableStateOf(if (active != null && File(root, active).isFile && !Secret.containsMatchIn(active)) setOf(active) else emptySet())
    var expanded by mutableStateOf(active?.split('/')?.dropLast(1)?.runningReduce { a, b -> "$a/$b" }?.toSet() ?: emptySet())
    var prompt by mutableStateOf("")
    var status by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
}

private fun scan(root: File): List<Entry> {
    val out = ArrayList<Entry>()
    var count = 0
    fun walk(dir: File, prefix: String, depth: Int): List<String> {
        val under = ArrayList<String>()
        val kids = dir.listFiles().orEmpty().sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
        for (k in kids) {
            val rel = prefix + k.name
            // Links could point outside the project.
            if (k.canonicalPath != File(dir.canonicalFile, k.name).path) continue
            if (k.isDirectory) {
                if (k.name in Skip) continue
                val at = out.size
                val inner = walk(k, "$rel/", depth + 1)
                if (inner.isNotEmpty()) { out.add(at, Entry(rel, k.name, depth, true, inner)); under += inner }
            } else if (count < MAX_LISTED && !Secret.containsMatchIn(rel) && !k.name.endsWith(".bloomtmp")) {
                out += Entry(rel, k.name, depth, false, listOf(rel)); under += rel; count++
            }
        }
        return under
    }
    walk(root, "", 0)
    return out
}

/** Tick files or folders, optionally type a prompt, attach to ChatGPT. Used by the overlay and by Code with AI. */
@Composable
fun FilePicker(state: PickerState, onSent: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember(state) { mutableStateOf<List<Entry>?>(null) }
    var typing by remember { mutableStateOf(false) }
    LaunchedEffect(state) { entries = withContext(Dispatchers.IO) { scan(state.root) } }

    val all = remember(entries) { entries.orEmpty().filter { !it.dir }.map { it.rel } }
    val count = all.count { it in state.selected }
    val visible = entries.orEmpty().filter { e -> e.rel.split('/').dropLast(1).runningReduce { a, b -> "$a/$b" }.all { it in state.expanded } }
    // Shrink the list while the keyboard is up so the prompt and button stay reachable.
    val listHeight = if (typing) 96.dp else (LocalConfiguration.current.screenHeightDp * 0.34f).dp

    fun send(asText: Boolean) {
        state.busy = true; state.status = null
        scope.launch {
            try {
                val chosen = all.filter { it in state.selected }
                val file = withContext(Dispatchers.IO) { ProjectBundle.build(context, state.root, chosen, asText) }
                state.status = ProjectBundle.share(context, file, state.prompt)
                if (state.status == null) { state.prompt = ""; onSent() }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { state.status = e.message ?: "Could not attach those files." }
            finally { state.busy = false }
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$count of ${all.size} selected", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            TextButton({ state.selected = all.toSet() }, enabled = all.isNotEmpty()) { Text("Select all") }
            TextButton({ state.selected = emptySet() }, enabled = count > 0) { Text("Clear") }
        }
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = Bloom.colors.tile) {
            if (entries == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            else if (all.isEmpty()) Text("No files in this project.", Modifier.padding(16.dp))
            else LazyColumn(Modifier.heightIn(max = listHeight)) {
                items(visible, key = { it.rel }) { e ->
                    val ticked = e.files.count { it in state.selected }
                    val box = when (ticked) { 0 -> ToggleableState.Off; e.files.size -> ToggleableState.On; else -> ToggleableState.Indeterminate }
                    val toggle = { state.selected = if (box == ToggleableState.On) state.selected - e.files.toSet() else state.selected + e.files }
                    val open = e.rel in state.expanded
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            if (e.dir) state.expanded = if (open) state.expanded - e.rel else state.expanded + e.rel else toggle()
                            Unit
                        }
                            .padding(start = (8 + e.depth * 16).dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (e.dir) Icon(if (open) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowRight, if (open) "Close folder" else "Open folder", Modifier.size(20.dp))
                        else Spacer(Modifier.width(20.dp))
                        Icon(if (e.dir) Icons.Rounded.Folder else Icons.Rounded.Description, null, Modifier.padding(horizontal = 6.dp).size(18.dp), tint = Bloom.colors.muted)
                        Text(e.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TriStateCheckbox(box, toggle)
                    }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "Fix bugs" to "Find and fix the bugs in these files.",
                "Explain" to "Explain how this code works, in simple words.",
                "Add feature" to "Add this feature: ",
                "Clean up" to "Clean up this code without changing what it does.",
            ).forEach { (label, text) -> AssistChip({ state.prompt = text }, { Text(label) }) }
        }
        OutlinedTextField(
            state.prompt, { state.prompt = it }, Modifier.fillMaxWidth().onFocusChanged { typing = it.isFocused },
            placeholder = { Text("Prompt (or type it in ChatGPT)") }, maxLines = 3,
        )
        state.status?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        Button({ send(false) }, Modifier.fillMaxWidth(), enabled = count > 0 && !state.busy) {
            Icon(Icons.Rounded.AttachFile, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text(if (state.busy) "Packing…" else "Zip and attach")
        }
        TextButton({ send(true) }, Modifier.align(Alignment.CenterHorizontally), enabled = count > 0 && !state.busy) { Text("Send as one text file") }
    }
}
