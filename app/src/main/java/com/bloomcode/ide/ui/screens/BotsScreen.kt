package com.bloomcode.ide.ui.screens

import android.content.*
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.bots.BotManager
import com.bloomcode.ide.bots.BotManager.St
import com.bloomcode.ide.linux.LinuxRuntime
import com.bloomcode.ide.rpc.IdeEvent
import com.bloomcode.ide.rpc.RpcManager
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.BloomButton
import com.bloomcode.ide.ui.components.BloomTextField

@Composable
fun BotsScreen(vm: IdeViewModel, bottomInset: Dp) {
    val ctx = LocalContext.current
    val p = vm.current; val root = vm.files?.root
    val setup by LinuxRuntime.setup.collectAsState()
    val busy by LinuxRuntime.busy.collectAsState()
    val allStatus by BotManager.status.collectAsState()
    val allLogs by BotManager.logs.collectAsState()
    val ready = remember(setup, busy) { LinuxRuntime.installed(ctx) }
    val id = p?.id ?: ""
    remember(id) { BotManager.migrateEnv(ctx, id) }
    var cmd by remember(id) { mutableStateOf(BotManager.cfg(ctx, id)?.cmd ?: root?.let { BotManager.defaultCmd(it) } ?: "") }
    var auto by remember(id) { mutableStateOf(BotManager.cfg(ctx, id)?.auto ?: true) }
    var boot by remember(id) { mutableStateOf(BotManager.cfg(ctx, id)?.boot ?: false) }
    // Discord presence follows what this tab shows.
    val running = (allStatus[id] ?: St.Stopped) != St.Stopped
    val web = BotManager.isWebServer(cmd)
    LaunchedEffect(id, running, web) { RpcManager.post(IdeEvent.BotPanel(running, web)) }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = bottomInset + 16.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Bots and hosting", style = MaterialTheme.typography.headlineMedium) }
        if (!ready) item {
            Text("Host Discord bots and local websites on this phone. Setup downloads Debian Linux with apt-get, Node.js, Python and Git. It needs a few hundred MB, so use Wi-Fi and keep the app open.")
            if (setup.isNotEmpty()) Text(setup, color = if (setup.startsWith("Failed")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            if (LinuxRuntime.supported()) BloomButton("Set up Linux", { LinuxRuntime.install(ctx) }, enabled = !busy)
            else Text("This needs a 64-bit ARM phone.", color = MaterialTheme.colorScheme.error)
        }
        if (p == null || root == null) item { Text("Open a project first.") } else {
            // The env fields are edited in EnvPanel; anything not migrated yet is kept as it is.
            fun persist() = BotManager.save(ctx, id, root.path, cmd, BotManager.cfg(ctx, id)?.env ?: "", auto, boot)
            val st = allStatus[id] ?: St.Stopped
            item {
                Text("${p.name} · ${st.name}", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                BloomTextField(cmd, { cmd = it }, Modifier.fillMaxWidth(), placeholder = "Start command")
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Text("Auto-restart on crash", Modifier.weight(1f)); Switch(auto, { auto = it }) }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Text("Start when phone boots", Modifier.weight(1f)); Switch(boot, { boot = it }) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (st == St.Stopped) BloomButton("Start", { persist(); BotManager.start(ctx, id) }, enabled = ready)
                    else BloomButton("Stop", { BotManager.stop(id) }, destructive = true)
                    BloomButton("Restart", { persist(); BotManager.restart(ctx, id) }, secondary = true, enabled = ready)
                }
                Text("Files and variables are read when the process starts, so save, then Restart to apply changes.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    BloomButton("Keep alive", { runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }, secondary = true)
                    BloomButton("Autostart", { runCatching { ctx.startActivity(Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }, secondary = true)
                }
            }
            item { EnvPanel(id, root) }
            item {
                // Offers to open the address a local server printed.
                val port = if (st == St.Running) localPort(allLogs[id].orEmpty().takeLast(200).map { it.s }) else null
                if (port != null) BloomButton("Open http://127.0.0.1:$port", {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:$port")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                })
                BotConsole(id, allLogs[id].orEmpty(), st)
            }
        }
    }
}

private val LOCAL_ADDRESS = Regex("(?:localhost|127\\.0\\.0\\.1|0\\.0\\.0\\.0|\\[::\\]|\\bport)\\)?[\\s:]{1,3}(\\d{4,5})\\b", RegexOption.IGNORE_CASE)

private fun localPort(lines: List<String>): Int? =
    lines.asReversed().firstNotNullOfOrNull { LOCAL_ADDRESS.find(it)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { p -> p in 1024..65535 } }
