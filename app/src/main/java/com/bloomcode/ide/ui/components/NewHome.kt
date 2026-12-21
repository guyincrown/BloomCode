@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.bloomcode.ide.ui.components

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.data.Project
import com.bloomcode.ide.editor.Language
import com.bloomcode.ide.git.ChangeKind
import com.bloomcode.ide.git.FileChange
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.BloomShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Glance(val lang: Language?, val branch: String?, val changed: Int)

fun ago(time: Long): String =
    DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

/** The open project: what it is written in, its branch and what is uncommitted. All read from disk. */
@Composable
fun NowCard(vm: IdeViewModel, p: Project, onOpen: () -> Unit, onMenu: () -> Unit) {
    val info by produceState<Glance?>(null, p.id, p.lastOpened) {
        value = withContext(Dispatchers.IO) {
            val dir = vm.c.projects.dir(p)
            val main = dir.walkTopDown()
                .onEnter { it.name != "node_modules" && it.name != ".git" }
                .filter { it.isFile && it.extension.isNotEmpty() && it.extension !in setOf("json", "md", "txt", "lock") }
                .take(400).groupBy { it.extension }.maxByOrNull { it.value.size }?.value?.first()
            val st = if (vm.c.git.isRepo(dir)) runCatching { vm.c.git.status(dir) }.getOrNull() else null
            Glance(main?.let { Language.fromFileName(it.name) }, st?.branch, st?.changes?.distinctBy { it.path }?.size ?: 0)
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(BloomShape.cardLarge).background(Bloom.colors.tile).hairline(BloomShape.cardLarge)
            .combinedClickable(onLongClick = onMenu, onClick = onOpen).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            info?.lang?.let { LangBadge(it, size = 44.dp); Spacer(Modifier.width(14.dp)) }
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Opened " + ago(p.lastOpened), style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            }
            BloomIconButton(Icons.Rounded.MoreVert, "Project options", onMenu, filled = false)
        }
        info?.let { g ->
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(g.branch ?: "No Git yet", style = MaterialTheme.typography.labelLarge)
                if (g.branch != null) Text(
                    when (g.changed) { 0 -> "All committed"; 1 -> "1 file changed"; else -> "${g.changed} files changed" },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (g.changed == 0) Bloom.colors.muted else Bloom.colors.warning,
                )
            }
        }
    }
}

/** One bar showing what kind of changes are waiting, with a count under it for each. */
@Composable
fun ChangeBar(changes: List<FileChange>) {
    val files = changes.distinctBy { it.path }
    val parts = listOf(
        Triple("new", files.count { it.kind == ChangeKind.Added || it.kind == ChangeKind.Untracked }, Bloom.colors.success),
        Triple("edited", files.count { it.kind == ChangeKind.Modified }, Bloom.colors.warning),
        Triple("deleted", files.count { it.kind == ChangeKind.Removed || it.kind == ChangeKind.Missing }, MaterialTheme.colorScheme.error),
        Triple("conflicts", files.count { it.kind == ChangeKind.Conflict }, MaterialTheme.colorScheme.primary),
    ).filter { it.second > 0 }
    if (parts.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            parts.forEach { Box(Modifier.weight(it.second.toFloat()).fillMaxHeight().background(it.third)) }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            parts.forEach { Text("${it.second} ${it.first}", style = MaterialTheme.typography.labelMedium, color = it.third) }
        }
    }
}
