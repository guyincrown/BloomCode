package com.bloomcode.ide.ui.screens

import android.content.*
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.bots.BotManager
import com.bloomcode.ide.bots.BotManager.St
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.BloomButton
import com.bloomcode.ide.ui.components.BloomTextField

@Composable
fun BotsScreen(vm: IdeViewModel, bottomInset: Dp) {
    val ctx = LocalContext.current
    val p = vm.current; val root = vm.files?.root
    val setup by BotManager.setup.collectAsState()
    val allStatus by BotManager.status.collectAsState()
    val allLogs by BotManager.logs.collectAsState()
    var ready by remember(setup) { mutableStateOf(BotManager.installed(ctx)) }
    val id = p?.id ?: ""
    var cmd by remember(id) { mutableStateOf(BotManager.cfg(ctx, id)?.cmd ?: root?.let { BotManager.defaultCmd(it) } ?: "") }
    var env by remember(id) { mutableStateOf(normEnv(BotManager.cfg(ctx, id)?.env ?: "")) }
    var auto by remember(id) { mutableStateOf(BotManager.cfg(ctx, id)?.auto ?: true) }
    var showToken by remember { mutableStateOf(false) }
    var boot by remember(id) { mutableStateOf(BotManager.cfg(ctx, id)?.boot ?: false) }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = bottomInset + 16.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Bots", style = MaterialTheme.typography.headlineMedium) }
        if (!ready) item {
            Text("Run Discord bots on this phone. This downloads a small Linux (Alpine) with Node.js and Python, roughly 150 MB.")
            if (setup.isNotEmpty()) Text(setup, color = if (setup.startsWith("Failed")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            BloomButton("Install runtime", { BotManager.install(ctx) }, enabled = !setup.endsWith("…"))
        } else if (p == null || root == null) item { Text("Open a project first.") } else {
            fun persist() = BotManager.save(ctx, id, root.path, cmd, env, auto, boot)
            val st = allStatus[id] ?: St.Stopped
            item {
                Text("${p.name} · ${st.name}", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                BloomTextField(cmd, { cmd = it }, Modifier.fillMaxWidth(), placeholder = "Start command")
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BloomTextField(tokenOf(env), { env = joinEnv(othersOf(env), it.trim()) }, Modifier.weight(1f), placeholder = "Bot token", secret = !showToken)
                    com.bloomcode.ide.ui.components.BloomIconButton(
                        if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        if (showToken) "Hide token" else "Show token", { showToken = !showToken }, size = 44.dp)
                }
                Spacer(Modifier.height(8.dp))
                BloomTextField(othersOf(env), { env = joinEnv(it, tokenOf(env)) }, Modifier.fillMaxWidth(), placeholder = "Other variables: KEY=value, one per line", singleLine = false)
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Text("Auto-restart on crash", Modifier.weight(1f)); Switch(auto, { auto = it }) }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Text("Start when phone boots", Modifier.weight(1f)); Switch(boot, { boot = it }) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (st == St.Stopped) BloomButton("Start", { persist(); BotManager.start(ctx, id) })
                    else BloomButton("Stop", { BotManager.stop(id) }, destructive = true)
                    BloomButton("Restart", { persist(); BotManager.restart(ctx, id) }, secondary = true)
                }
                Text("Files are read live from the project, so edit, save, then Restart to apply changes.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    BloomButton("Keep alive", { runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }, secondary = true)
                    BloomButton("Autostart", { runCatching { ctx.startActivity(Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }, secondary = true)
                }
            }
            item { BotConsole(id, allLogs[id].orEmpty(), st) }
        }
    }
}

// The token lives in its own hidden-by-default field but is stored as the first DISCORD_TOKEN line of the env text.
private const val TK = "DISCORD_TOKEN"
private fun isTok(line: String) = line.substringBefore('=').trim() == TK
private fun tokenOf(env: String) = env.lines().firstOrNull { isTok(it) }?.substringAfter('=', "")?.trim()?.removeSurrounding("\"") ?: ""
private fun othersOf(env: String) = if (env.startsWith("$TK=")) env.substringAfter('\n', "") else env
private fun joinEnv(others: String, token: String) = if (token.isEmpty()) others else "$TK=$token\n$others"
private fun normEnv(env: String) = joinEnv(env.lines().filter { !isTok(it) }.joinToString("\n"), tokenOf(env))
