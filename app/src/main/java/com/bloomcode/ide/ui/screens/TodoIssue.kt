package com.bloomcode.ide.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.hub.GhHttp
import com.bloomcode.ide.hub.GhMisc
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.OpenFile
import com.bloomcode.ide.ui.components.BloomChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val TodoLine = Regex("(?i)(//|#|/\\*|<!--|--)\\s*TODO[:\\s-]*(.*)")

/**
 * Shown above the editor while the caret is on a TODO line of a file opened from GitHub. A long-press places the caret
 * there, then one tap creates an issue that links to the line.
 */
@Composable
fun TodoIssueBar(of: OpenFile, vm: IdeViewModel) {
    val draft = remember(of.file.path) { vm.c.remoteDrafts.forFile(of.file) } ?: return
    val text = of.value.text
    val caret = of.value.selection.start.coerceIn(0, text.length)
    val lineStart = text.lastIndexOf('\n', caret - 1) + 1
    val lineEnd = text.indexOf('\n', caret).let { if (it < 0) text.length else it }
    val line = text.substring(lineStart, lineEnd)
    val m = TodoLine.find(line) ?: return
    val lineNo = text.substring(0, lineStart).count { it == '\n' } + 1
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        BloomChip(if (busy) "Creating issue…" else "TODO to GitHub issue", false, {
            if (busy) return@BloomChip
            busy = true
            val title = "TODO: " + m.groupValues[2].trim().trimEnd('*', '/', '>', '-', ' ').ifEmpty { "in ${of.file.name}" }.take(80)
            val body = "Found in `${draft.path}` line $lineNo:\n\n```\n${line.trim().take(300)}\n```\n\nhttps://github.com/${draft.repo}/blob/${draft.branch.ifEmpty { "HEAD" }}/${draft.path}#L$lineNo"
            scope.launch {
                try {
                    val url = withContext(Dispatchers.IO) { GhMisc.createIssue(vm.c.secrets.gitToken(), draft.repo, title, body) }
                    vm.toast("Issue created: $url")
                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { vm.toast(GhHttp.friendly(e)) }
                finally { busy = false }
            }
        }, leading = Icons.Rounded.BugReport)
    }
}
