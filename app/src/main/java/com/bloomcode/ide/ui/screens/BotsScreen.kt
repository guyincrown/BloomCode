package com.bloomcode.ide.ui.screens

import com.bloomcode.ide.ui.components.BloomChip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Canvas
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
    var tab by remember(id) { mutableStateOf(0) }
    remember(id) { BotManager.migrateEnv(ctx, id) }
    var cmd by remember(id) { mutableStateOf(BotManager.cfg(ctx, id)?.cmd ?: root?.let { BotManager.defaultCmd(it) } ?: "") }
    var auto by remember(id) { mutableStateOf(BotManager.cfg(ctx, id)?.auto ?: true) }
    var boot by remember(id) { mutableStateOf(BotManager.cfg(ctx, id)?.boot ?: false) }
    // Discord presence follows what this tab shows.
    val running = allStatus[id] == St.Running
    val web = BotManager.isWebServer(cmd)
    LaunchedEffect(id, running, web) {
        RpcManager.post(IdeEvent.BotPanel(false, web))
        // Say Online only once the process has stayed up, not the moment Start is pressed.
        if (running) { kotlinx.coroutines.delay(8000); RpcManager.post(IdeEvent.BotPanel(true, web)) }
    }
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
                var use by remember(id) { mutableStateOf("") }
                LaunchedEffect(id, st) {
                    use = ""
                    var last = -1L
                    while (st == St.Running) {
                        val (mb, ticks) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { BotManager.usage(id) }
                        // Android counts 100 ticks a second; the sample is 2 seconds apart.
                        if (last >= 0) use = "RAM $mb MB · CPU ${((ticks - last) / 2).coerceAtLeast(0)}%"
                        last = ticks
                        kotlinx.coroutines.delay(2000)
                    }
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotStatusIcon(st)
                    Text("${p.name} · ${st.name}", style = MaterialTheme.typography.titleMedium)
                }
                if (use.isNotEmpty()) Text(use, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (st == St.Stopped) BloomButton("Start", { persist(); BotManager.start(ctx, id) }, enabled = ready)
                    else BloomButton("Stop", { BotManager.stop(id) }, destructive = true)
                    BloomButton("Restart", { persist(); BotManager.restart(ctx, id) }, secondary = true, enabled = ready)
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Console" to Icons.Rounded.Terminal, "Files" to Icons.Rounded.Folder, "Variables" to Icons.Rounded.Key, "Settings" to Icons.Rounded.Settings)
                        .forEachIndexed { i, (title, icon) -> BloomChip(title, tab == i, { tab = i }, leading = icon) }
                }
            }
            when (tab) {
                0 -> item {
                    val port = if (st == St.Running) localPort(allLogs[id].orEmpty().takeLast(200).map { it.s }) else null
                    if (port != null) BloomButton("Open http://127.0.0.1:$port", {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:$port")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    })
                    BotConsole(id, allLogs[id].orEmpty(), st)
                }
                1 -> item { BotFiles(root) }
                2 -> item { EnvPanel(id, root) }
                else -> item {
                    var pkg by remember { mutableStateOf("") }
                    fun install(c: String) { BotManager.install(ctx, id, root.path, c); tab = 0 }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Start command")
                        BloomTextField(cmd, { cmd = it }, Modifier.fillMaxWidth(), placeholder = "Start command")
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Text("Auto-restart on crash", Modifier.weight(1f)); Switch(auto, { auto = it; persist() }) }
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Text("Start when phone boots", Modifier.weight(1f)); Switch(boot, { boot = it; persist() }) }
                        BloomButton("Save", { persist() }, secondary = true)
                        BloomButton("Install common packages", { install(COMMON_PACKAGES) }, enabled = ready)
                        Text("ffmpeg, Pillow, sharp, voice and build libraries. Large download, keep the app open.", style = MaterialTheme.typography.bodySmall)
                        BloomTextField(pkg, { pkg = it }, Modifier.fillMaxWidth(), placeholder = "Package name")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val ok = ready && pkg.matches(Regex("[A-Za-z0-9@][A-Za-z0-9@/._ \\[\\]=-]*"))
                            BloomButton("npm", { install("npm install $pkg") }, secondary = true, enabled = ok)
                            BloomButton("pip", { install("pip install '$pkg'") }, secondary = true, enabled = ok)
                            BloomButton("apt", { install("apt-get install -y $pkg") }, secondary = true, enabled = ok)
                        }
                        BloomButton("Keep alive (battery)", { runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }, secondary = true)
                        BloomButton("Autostart", { runCatching { ctx.startActivity(Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }, secondary = true)
                    }
                }
            }
        }
    }
}

private const val COMMON_PACKAGES = "apt-get update && apt-get install -y ffmpeg build-essential python3-dev python3-pip pkg-config " +
    "libvips-dev libcairo2-dev libpango1.0-dev libjpeg-dev libgif-dev librsvg2-dev libopus-dev libsodium-dev libffi-dev imagemagick sqlite3 git curl unzip " +
    "&& pip install pillow requests python-dotenv 'discord.py[voice]' yt-dlp " +
    "&& if [ -f package.json ]; then npm install sharp; fi"

private val LOCAL_ADDRESS = Regex("(?:localhost|127\\.0\\.0\\.1|0\\.0\\.0\\.0|\\[::\\]|\\bport)\\)?[\\s:]{1,3}(\\d{4,5})\\b", RegexOption.IGNORE_CASE)

private fun localPort(lines: List<String>): Int? =
    lines.asReversed().firstNotNullOfOrNull { LOCAL_ADDRESS.find(it)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { p -> p in 1024..65535 } }

/** BloomCode's own status mark: a ring with a core. Filled when running, half when restarting, hollow when stopped. */
@Composable
private fun BotStatusIcon(st: St) {
    val color = when (st) {
        St.Running -> Color(0xFF4ADE80)
        St.Restarting -> Color(0xFFFBBF24)
        St.Stopped -> Color(0xFF8B929C)
    }
    Canvas(Modifier.size(18.dp)) {
        drawCircle(color, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        if (st == St.Running) drawCircle(color, size.minDimension / 4)
        if (st == St.Restarting) drawArc(color, -90f, 180f, true, topLeft = center - Offset(size.width / 4, size.height / 4), size = size / 2f)
    }
}
