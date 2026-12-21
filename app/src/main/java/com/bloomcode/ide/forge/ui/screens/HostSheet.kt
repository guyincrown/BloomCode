package com.bloomcode.ide.forge.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.forge.data.Bot
import com.bloomcode.ide.forge.data.Lang
import com.bloomcode.ide.forge.ui.Actions
import com.bloomcode.ide.forge.ui.components.*
import com.bloomcode.ide.forge.ui.theme.Forge
import com.bloomcode.ide.forge.ui.theme.ForgeIcons

private const val WISPBYTE = "https://wispbyte.com/"
private val Hosts = listOf("Wispbyte", "Other panel", "VPS / Termux")

/** Startup command for the project's language: installs the dependencies, then runs the bot. */
fun startupCommand(lang: Lang): String = if (lang == Lang.Python) "pip install -r requirements.txt && python main.py" else "npm install && npm start"

/**
 * Hosting guide. BotForge cannot sign in to a host for you, so it prepares what every host needs (a ZIP with the files at the top
 * level and no token inside, the startup command and the TOKEN line) and walks through the host's panel.
 */
@Composable
fun HostSheet(bot: Bot, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    var host by remember { mutableStateOf(Hosts[0]) }
    val runtime = if (bot.lang == Lang.Python) "Python" else "Node.js"
    val cmd = startupCommand(bot.lang)
    ForgeSheet(onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Host ${bot.name.ifBlank { "your bot" }}", style = MaterialTheme.typography.titleLarge)
            Text("Run it 24/7 without keeping your phone on. Pick where.", style = MaterialTheme.typography.bodyMedium, color = Forge.colors.muted)
            ChipRow(Hosts, host) { host = it }
            if (host == "Wispbyte") com.bloomcode.ide.ui.components.BrandLogo("wispbyte")
            val steps = when (host) {
                "Wispbyte" -> listOf(
                    "Make a free account at wispbyte.com and create a new server. Choose $runtime.",
                    "Tap “Export hosting ZIP” below and upload it in the server's file manager, then unzip it. The files are at the top level and your token is not inside.",
                    "Set the startup command to the one below.",
                    "Add your bot token as an environment variable named TOKEN (or put TOKEN=your-token in a .env file on the server).",
                    "Start the server and watch the console for “Logged in”.",
                )
                "Other panel" -> listOf(
                    "Create a $runtime server on your panel (Pterodactyl and similar).",
                    "Upload and unzip the hosting ZIP.",
                    "Set the startup command to the one below.",
                    "Add TOKEN as a variable or in a .env file, then start the server.",
                )
                else -> listOf(
                    "Install ${if (bot.lang == Lang.Python) "Python 3.10+" else "Node.js 18+"} on the machine (Termux: pkg install ${if (bot.lang == Lang.Python) "python" else "nodejs"}).",
                    "Copy the project there (or use “Run in terminal” on the project page for Termux).",
                    "Create a .env file with TOKEN=your-token and run the command below.",
                    "Keep it alive with pm2, systemd or screen on a VPS.",
                )
            }
            SettingsCard {
                steps.forEachIndexed { i, s ->
                    if (i > 0) Divider()
                    SettingsRow(ForgeIcons.Hash, "Step ${i + 1}", s)
                }
            }
            SectionLabel("Startup command")
            ForgeCard { Text(cmd, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)) }
            Text("Panels differ a little; if a step does not match what you see, follow the host's own guide for the same idea.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
            ForgeButton("Export hosting ZIP", { Actions.shareZip(ctx, bot, flat = true) }, Modifier.fillMaxWidth(), ForgeIcons.Share)
            ForgeButton("Copy startup command", { Actions.copy(ctx, "Startup command", cmd) }, Modifier.fillMaxWidth(), ForgeIcons.Copy, secondary = true)
            ForgeButton("Copy TOKEN line", { Actions.copy(ctx, "TOKEN", "TOKEN=") }, Modifier.fillMaxWidth(), ForgeIcons.Copy, secondary = true)
            if (host == "Wispbyte") ForgeButton("Open Wispbyte", { runCatching { uri.openUri(WISPBYTE) } }, Modifier.fillMaxWidth(), ForgeIcons.Globe, secondary = true)
        }
    }
}
