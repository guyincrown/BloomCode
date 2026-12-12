package com.bloomcode.ide.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.data.EnvVar
import com.bloomcode.ide.runtime.BotState
import com.bloomcode.ide.runtime.LineKind
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.BloomShape
import kotlinx.coroutines.delay

@Composable
fun BotScreen(vm: IdeViewModel, bottomInset: Dp) {
    val project = vm.current
    val settings by vm.settings.collectAsState()
    val ctx = LocalContext.current
    if (project == null) {
        Column(Modifier.fillMaxSize()) {
            BloomTopBar("Bot")
            EmptyState(Icons.Rounded.SmartToy, "No project open", "Open a Discord bot project, or create one from the Discord bot template.")
        }
        return
    }
    val bot = remember(project.id) { vm.c.bot(project) }
    var showConfig by remember { mutableStateOf(false) }
    var showBackground by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(bot.state) { while (bot.state == BotState.Running) { now = System.currentTimeMillis(); delay(1000) } }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun ensureNotifPermission() { if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) }

    val stateText = when (bot.state) {
        BotState.Stopped -> "Stopped"
        BotState.Installing -> "Installing…"
        BotState.Running -> "Running · ${formatUptime(now - bot.startedAt)}"
        BotState.Crashed -> "Stopped unexpectedly (exit ${bot.lastExit ?: "?"})"
    }
    Column(Modifier.fillMaxSize()) {
        BloomTopBar("Bot", subtitle = project.name, actions = {
            BloomIconButton(Icons.Rounded.Info, "Background execution", { showBackground = true })
            BloomIconButton(Icons.Rounded.Tune, "Configure", { showConfig = true })
        })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsCard {
                SettingsRow(Icons.Rounded.SmartToy, stateText, when {
                    !bot.hasPackageJson -> "No package.json in this project"
                    !bot.installed -> "discord.js is not installed"
                    bot.missingConfig().isNotEmpty() -> "Missing: ${bot.missingConfig().joinToString()}"
                    else -> "Entry: ${bot.entry()}"
                })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                when (bot.state) {
                    BotState.Running -> {
                        BloomButton("Stop", { bot.stop() }, Modifier.weight(1f), Icons.Rounded.Stop, destructive = true)
                        BloomButton("Restart", { bot.restart()?.let { vm.toast(it) } }, Modifier.weight(1f), Icons.Rounded.RestartAlt, secondary = true)
                    }
                    BotState.Installing -> BloomButton("Installing…", {}, Modifier.weight(1f), enabled = false)
                    else -> {
                        BloomButton("Run", { ensureNotifPermission(); bot.start()?.let { vm.toast(it) } }, Modifier.weight(1f), Icons.Rounded.PlayArrow)
                        BloomButton(if (bot.installed) "Reinstall" else "Install discord.js", { ensureNotifPermission(); bot.install() }, Modifier.weight(1f), Icons.Rounded.Download, secondary = true)
                    }
                }
            }
            QuickPushCard(vm, project)
            SettingsCard {
                SwitchRow(Icons.Rounded.BugReport, "Debug mode", "Sets DEBUG=* and verbose logging on the next start", bot.debug, { bot.updateDebug(it) })
                SwitchRow(Icons.Rounded.Autorenew, "Restart after a crash", "Up to a few attempts with a delay; not a hosting service", bot.autoRestart, { bot.autoRestart = it })
            }
        }
        SectionLabel("Logs")
        Box(Modifier.weight(1f).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = bottomInset + 8.dp).clip(BloomShape.card).background(Bloom.colors.editorBg)) {
            if (bot.log.lines.isEmpty()) Text("Bot output appears here. Tokens and secrets are masked.", Modifier.padding(16.dp), color = Bloom.colors.muted, style = MaterialTheme.typography.bodyMedium)
            else LogView(bot.log, settings.terminalFontSize, Modifier.fillMaxSize())
        }
    }
    if (showConfig) EnvSheet(vm, project.id, "Bot configuration", onDone = { bot.onConfigured() }, onDismiss = { showConfig = false }, dir = vm.c.projects.dir(project))
    if (showBackground) BloomSheet({ showBackground = false }) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Running in the background", style = MaterialTheme.typography.titleLarge)
            Text("While a bot or command runs, BloomCode shows a notification and keeps a foreground service alive. That lets it keep running when you switch apps.", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
            Text("Android can still stop it: battery saver, aggressive vendor battery managers, low memory, or you swiping the app away on some devices. If the bot keeps dying, exclude BloomCode from battery optimization.", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
            Text("This is not hosting. A phone sleeps, loses network and reboots. For a bot that must stay online, deploy it to a server.", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
            BloomButton("Battery optimization settings", {
                try { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                catch (e: Exception) { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }, Modifier.fillMaxWidth(), Icons.Rounded.BatteryAlert, secondary = true)
        }
    }
}

private fun formatUptime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%dh %02dm".format(s / 3600, s % 3600 / 60) else "%dm %02ds".format(s / 60, s % 60)
}

/** Environment variable editor. Secret values are masked and stored encrypted, never in the project folder. */
@Composable
fun EnvSheet(vm: IdeViewModel, projectId: String, title: String, onDone: () -> Unit, onDismiss: () -> Unit, dir: java.io.File? = null) {
    var vars by remember { mutableStateOf(vm.c.secrets.env(projectId).toMutableList().also { list ->
        if (list.none { it.key == "DISCORD_TOKEN" }) list.add(0, EnvVar("DISCORD_TOKEN", "", true))
    }.toList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val example = remember(dir) { dir?.let { d -> listOf(".env.example", ".env.sample", "example.env").map { java.io.File(d, it) }.firstOrNull { it.isFile } } }
    fun merge(entries: List<Pair<String, String>>, overwrite: Boolean): Int {
        val cur = vars.toMutableList(); var n = 0
        for ((k, v) in entries) {
            val idx = cur.indexOfFirst { it.key == k }
            if (idx >= 0) { if (overwrite && v.isNotEmpty() && cur[idx].value != v) { cur[idx] = cur[idx].copy(value = v); n++ } }
            else { cur.add(EnvVar(k, v, looksSecret(k))); n++ }
        }
        vars = cur.toList(); return n
    }
    BloomSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text("Stored encrypted on this device with an Android Keystore key. Values marked secret are hidden and masked in logs. They are not written into your project files, so they are not committed or exported.", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            vars.forEachIndexed { i, v ->
                Column(Modifier.clip(BloomShape.card).background(Bloom.colors.tile).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BloomTextField(v.key, { k -> vars = vars.toMutableList().also { it[i] = v.copy(key = k.uppercase().filter { c -> c.isLetterOrDigit() || c == '_' }) } }, placeholder = "NAME", monospace = true)
                    BloomTextField(v.value, { x -> vars = vars.toMutableList().also { it[i] = v.copy(value = x) } }, placeholder = "value", secret = v.secret, monospace = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Secret", Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
                        BloomSwitch(v.secret, { s -> vars = vars.toMutableList().also { it[i] = v.copy(secret = s) } })
                        Spacer(Modifier.width(8.dp))
                        BloomIconButton(Icons.Rounded.Delete, "Remove ${v.key}", { vars = vars.toMutableList().also { it.removeAt(i) } }, filled = false)
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (example != null) BloomButton("From ${example.name}", {
                    val n = try { merge(parseEnvText(example.readText()), false) } catch (e: Exception) { -1 }
                    vm.toast(if (n < 0) "Could not read ${example.name}" else if (n == 0) "Nothing new to add" else "Added $n variable${if (n == 1) "" else "s"}")
                }, Modifier.weight(1f), Icons.Rounded.FileDownload, secondary = true)
                BloomButton("Paste .env", {
                    val n = merge(parseEnvText(clipboard.getText()?.text.orEmpty()), true)
                    vm.toast(if (n == 0) "Copy KEY=value lines first" else "Filled $n variable${if (n == 1) "" else "s"}")
                }, Modifier.weight(1f), Icons.Rounded.ContentPaste, secondary = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                BloomButton("Add variable", { vars = vars + EnvVar("", "", false) }, Modifier.weight(1f), Icons.Rounded.Add, secondary = true)
                BloomButton("Save", {
                    val keys = vars.filter { it.key.isNotBlank() }
                    if (keys.map { it.key }.toSet().size != keys.size) error = "Variable names must be unique"
                    else { vm.c.secrets.setEnv(projectId, keys); onDone(); onDismiss(); vm.toast("Configuration saved") }
                }, Modifier.weight(1f), Icons.Rounded.Check)
            }
        }
    }
}
