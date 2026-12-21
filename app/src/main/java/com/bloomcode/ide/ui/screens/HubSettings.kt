package com.bloomcode.ide.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.hub.RepoViewModel
import com.bloomcode.ide.hub.ToolsViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom

@Composable
fun HubSettingsSection(rv: RepoViewModel, tools: ToolsViewModel, inset: Dp) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { tools.refreshQueue() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = inset + 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsCard {
            SwitchRow(Icons.Rounded.Security, "Block commits with secrets", "Scans changed files for tokens, keys and .env files before every commit", rv.guardOn, { rv.setGuard(it) })
        }
        Text("Local Git commits and GitHub commits from the Hub both use this guard. A single commit can still be forced with \"Commit anyway\".",
            Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)

        SectionLabel("Notifications")
        SettingsCard {
            SwitchRow(Icons.Rounded.PlayCircle, "GitHub Actions", "Progress and result after a push; watched repos are checked in the background", tools.notifyActions, { tools.changeNotifyActions(it) })
            SwitchRow(Icons.Rounded.AccountTree, "Git & Pages", "Rejected push, queued commits, Pages deploys, blocked commits", tools.notifyGit, { tools.changeNotifyGit(it) })
            SwitchRow(Icons.Rounded.SmartToy, "Bot status", "Crashes and restarts of a hosted bot", tools.notifyBot, { tools.changeNotifyBot(it) })
            SettingsRow(Icons.Rounded.Notifications, "System notification settings", "Allow notifications and choose sounds per channel",
                onClick = { runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } })
        }
        Text("While BloomCode is open, a run you just pushed is checked every 10 seconds. In the background Android allows a check every 15 minutes at the shortest, only for repos marked with the star in Actions. " +
            "Instant push notifications would need a small server (GitHub webhook to a relay to Firebase); that is not part of the app.",
            Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)

        SectionLabel("Offline commit queue")
        if (tools.queue.isEmpty()) {
            Text("Nothing is waiting. Commits made without a network appear here and are sent automatically when a connection is back.",
                Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
        } else {
            tools.queue.forEach { q ->
                SettingsCard {
                    SettingsRow(
                        if (q.state == "pending") Icons.Rounded.Schedule else Icons.Rounded.Warning,
                        q.message.lines().first().take(60),
                        "${q.repo} · ${q.files.size} file${if (q.files.size == 1) "" else "s"} · " + when (q.state) { "pending" -> "waiting for a connection"; "conflict" -> "conflict: " + q.note; else -> "failed: " + q.note },
                        trailing = { BloomIconButton(Icons.Rounded.Delete, "Discard queued commit", { tools.discardQueued(q.id) }, filled = false, size = 36.dp, tint = MaterialTheme.colorScheme.error) },
                    )
                }
            }
            if (tools.queue.any { it.state != "pending" }) BloomButton("Try again", { tools.retryQueue() }, Modifier.padding(horizontal = 16.dp), Icons.Rounded.Replay, secondary = true)
            Text("Discarding a queued commit keeps your edits as drafts, so you can commit them again.", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
        }
    }
}
