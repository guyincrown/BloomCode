@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.bloomcode.ide.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.bloomcode.ide.hub.*
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom
import kotlinx.coroutines.delay

/** Lets the user pick a repository, then shows [content] for it. Used by Actions, Pages, Releases and Secrets. */
@Composable
internal fun RepoScope(
    hub: HubViewModel, tools: ToolsViewModel, rv: RepoViewModel, inset: Dp,
    actions: @Composable (String) -> Unit = {}, content: @Composable (String) -> Unit,
) {
    if (!hub.loggedIn) {
        EmptyState(Icons.Rounded.Lock, "Sign in first", "Open the GitHub tab and sign in.", Modifier.padding(bottom = inset), mood = com.bloomcode.ide.ui.components.BloomMood.Wave)
        return
    }
    LaunchedEffect(hub.loggedIn, hub.login) { if (rv.repos.isEmpty()) rv.loadRepos() }
    val repo = tools.repo
    androidx.activity.compose.BackHandler(repo != null) { tools.selectRepo(null) }
    if (repo == null) {
        var filter by remember { mutableStateOf("") }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BloomTextField(filter, { filter = it }, Modifier.weight(1f), placeholder = "Choose a repository", leading = Icons.Rounded.Search)
                BloomIconButton(Icons.Rounded.Refresh, "Refresh", { rv.loadRepos() })
            }
            rv.error?.let { Text(it, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            if (rv.loading && rv.repos.isEmpty()) LoadingState()
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = inset + 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(rv.repos.filter { it.fullName.contains(filter, true) }, key = { it.fullName }) { r ->
                    SettingsCard { SettingsRow(if (r.isPrivate) Icons.Rounded.Lock else Icons.Rounded.Folder, r.fullName, r.description.ifEmpty { "Default branch ${r.defaultBranch}" }, onClick = { tools.selectRepo(r.fullName) }) }
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BloomIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Choose another repository", { tools.selectRepo(null) })
                Text(repo, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                actions(repo)
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { content(repo) }
        }
    }
}

@Composable
internal fun ToolMessages(tools: ToolsViewModel) {
    tools.error?.let { Text(it, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    tools.info?.let { Text(it, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) }
}

private fun runIcon(r: Run): ImageVector = when {
    !r.completed -> Icons.Rounded.HourglassTop
    r.passed -> Icons.Rounded.CheckCircle
    r.conclusion == "cancelled" || r.conclusion == "skipped" -> Icons.Rounded.Cancel
    else -> Icons.Rounded.Error
}
private fun runLabel(r: Run) = if (!r.completed) r.status.replace('_', ' ') else r.conclusion.ifEmpty { "done" }.replace('_', ' ')
private fun stateLabel(status: String, conclusion: String) = if (status != "completed") status.replace('_', ' ') else conclusion.ifEmpty { "done" }.replace('_', ' ')

@Composable
private fun stateColor(status: String, conclusion: String): Color = when {
    status != "completed" -> Bloom.colors.muted
    conclusion == "success" -> MaterialTheme.colorScheme.primary
    conclusion == "cancelled" || conclusion == "skipped" -> Bloom.colors.muted
    else -> MaterialTheme.colorScheme.error
}

@Composable
fun ActionsSection(hub: HubViewModel, tools: ToolsViewModel, rv: RepoViewModel, inset: Dp) {
    RepoScope(hub, tools, rv, inset, actions = { name ->
        val on = name in tools.watched
        BloomIconButton(
            if (on) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (on) "Stop watching in the background" else "Watch in the background",
            { tools.toggleWatch(name) }, tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }) { repo -> ActionsBody(tools, repo, inset) }
}

@Composable
private fun ActionsBody(tools: ToolsViewModel, repo: String, inset: Dp) {
    LaunchedEffect(repo) { tools.loadRuns() }
    val open = tools.run
    val polling = tools.runs.any { !it.completed } || (open != null && !open.completed)
    val owner = LocalLifecycleOwner.current
    // Refresh every 10 s while something is running, but only while the app is on screen.
    LaunchedEffect(repo, polling) {
        if (!polling) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(10_000L)
                tools.loadRuns(silent = true)
                if (tools.run != null) tools.refreshJobs()
            }
        }
    }
    val log = tools.log
    androidx.activity.compose.BackHandler(open != null) { tools.closeRun() }
    androidx.activity.compose.BackHandler(log != null) { tools.closeLog() }
    when {
        log != null -> LogViewer(tools.logTitle, log, tools.logLoading, tools.logLive, tools.error, inset) { tools.closeLog() }
        open != null -> RunDetail(tools, open, inset)
        else -> RunList(tools, inset)
    }
}

@Composable
private fun RunList(tools: ToolsViewModel, inset: Dp) {
    PullToRefreshBox(isRefreshing = tools.loading, onRefresh = { tools.loadRuns() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = inset + 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "msg") {
                Column {
                    ToolMessages(tools)
                    if (tools.runs.isEmpty() && !tools.loading && tools.error == null) {
                        Text("No workflow runs yet. Pull down to refresh.", Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
                    }
                }
            }
            items(tools.runs, key = { it.id }) { r ->
                SettingsCard {
                    SettingsRow(
                        runIcon(r), r.name, "${r.branch} · ${r.sha.take(7)} · ${r.event}", onClick = { tools.openRun(r) },
                        trailing = { Tag(runLabel(r), color = stateColor(r.status, r.conclusion)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RunDetail(tools: ToolsViewModel, run: Run, inset: Dp) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = inset + 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "head") {
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(run.name, style = MaterialTheme.typography.titleMedium)
                Text("${run.branch} · ${run.sha.take(7)} · ${runLabel(run)}", style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BloomButton("All logs", { tools.openRunLog() }, icon = Icons.Rounded.Description, secondary = true)
                    if (run.failed) BloomButton("Re-run failed", { tools.rerunFailed() }, icon = Icons.Rounded.Replay, enabled = !tools.busy)
                    if (!run.completed) BloomButton("Cancel run", { tools.cancelRun() }, icon = Icons.Rounded.Cancel, secondary = true, destructive = true, enabled = !tools.busy)
                }
            }
        }
        item(key = "msg") { ToolMessages(tools) }
        items(tools.jobs, key = { it.id }) { j ->
            SettingsCard {
                SettingsRow(
                    when { j.status != "completed" -> Icons.Rounded.HourglassTop; j.conclusion == "success" -> Icons.Rounded.CheckCircle; j.conclusion == "skipped" -> Icons.Rounded.Cancel; else -> Icons.Rounded.Error },
                    j.name, j.failedSteps.takeIf { it.isNotEmpty() }?.let { "Failed: " + it.joinToString(", ") } ?: "Tap to read the log",
                    onClick = { tools.openJobLog(j) },
                    trailing = { Tag(stateLabel(j.status, j.conclusion), color = stateColor(j.status, j.conclusion)) },
                )
            }
        }
    }
}

private val ErrLine = Regex("(?i)(##\\[error\\]|\\berror\\b|\\bfailed\\b|exception|\\bfatal\\b)")

@Composable
private fun LogViewer(title: String, text: String, loading: Boolean, live: Boolean, error: String?, inset: Dp, onBack: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var query by remember { mutableStateOf("") }
    var errorsOnly by remember { mutableStateOf(false) }
    val lines = remember(text) { text.split('\n') }
    val shown = remember(lines, query, errorsOnly) {
        lines.filter { l -> (!errorsOnly || ErrLine.containsMatchIn(l)) && (query.isBlank() || l.contains(query, ignoreCase = true)) }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BloomIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
            Text(if (live) "$title · live" else title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BloomIconButton(Icons.Rounded.ContentCopy, "Copy shown lines", { clipboard.setText(AnnotatedString(shown.joinToString("\n").take(200_000))) }, enabled = !loading)
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BloomTextField(query, { query = it }, Modifier.weight(1f), placeholder = "Search the log", leading = Icons.Rounded.Search)
            BloomChip("Errors only", errorsOnly, { errorsOnly = !errorsOnly }, leading = Icons.Rounded.Error)
        }
        error?.let { Text(it, Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        if (loading) LoadingState()
        else {
            Text("${shown.size} of ${lines.size} lines", Modifier.padding(horizontal = 24.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(shown.size, live) { if (live && shown.isNotEmpty()) listState.scrollToItem(shown.size - 1) }
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = inset + 16.dp)) {
                items(shown.size) { i ->
                    val l = shown[i]
                    Text(
                        l, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp,
                        color = if (ErrLine.containsMatchIn(l)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
