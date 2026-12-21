package com.bloomcode.ide.forge.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.data.Keys
import com.bloomcode.ide.forge.rpc.ForgeEvent
import com.bloomcode.ide.forge.ui.Nav
import com.bloomcode.ide.forge.ui.Route
import com.bloomcode.ide.forge.ui.components.ForgeLogo
import com.bloomcode.ide.forge.ui.components.ForgeTopBar
import com.bloomcode.ide.forge.ui.components.NavBarClearance
import com.bloomcode.ide.forge.ui.components.PresenceEffect
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.screens.BotSection
import com.bloomcode.ide.ui.screens.ServerSection
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.LocalSettings

@Composable
private fun navInset() = NavBarClearance + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/** BotForge > Live: connect a bot with its token, see its status and ping, and push files to GitHub for the host. */
@Composable
fun ForgeLiveScreen(vm: IdeViewModel) {
    var page by rememberSaveable { mutableStateOf("bot") }
    PresenceEffect(page) { ForgeEvent.Live(page != "bot") }
    Column(Modifier.fillMaxSize()) {
        ForgeTopBar("Live", subtitle = "Run it and keep it updated", large = true, leading = { ForgeLogo(38.dp) })
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BloomChip("My bot", page == "bot", { page = "bot" }, leading = Icons.Rounded.SmartToy)
            BloomChip("Hosting", page == "server", { page = "server" }, leading = Icons.Rounded.CloudUpload)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (page == "bot") BotSection(vm, navInset()) else ServerSection(vm, navInset())
        }
    }
}

/** BotForge > Settings: what Discord shows while you build, GitHub defaults, and About. */
@Composable
fun ForgeSettingsScreen(vm: IdeViewModel) {
    val rpc = LocalSettings.current.rpc
    PresenceEffect(Unit) { ForgeEvent.Settings("BotForge") }
    Column(Modifier.fillMaxSize()) {
        ForgeTopBar("Settings", subtitle = "BotForge", large = true, leading = { ForgeLogo(38.dp) })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = navInset() + 16.dp)) {
            SectionLabel("Discord activity")
            SettingsCard {
                SwitchRow(Icons.Rounded.Sensors, "Show activity on Discord", "What you are doing in the app", rpc.enabled, { vm.set(Keys.rpcEnabled, it) })
                SwitchRow(Icons.Rounded.VisibilityOff, "Private mode", "Only a generic line is shown", rpc.privateMode, { vm.set(Keys.rpcPrivate, it) }, enabled = rpc.enabled)
                SwitchRow(Icons.Rounded.Badge, "Project name", "Show which bot project is open", rpc.showProject, { vm.set(Keys.rpcProject, it) }, enabled = rpc.enabled && !rpc.privateMode)
                SwitchRow(Icons.Rounded.Terminal, "Command and event names", "Show what you are editing", rpc.showFile, { vm.set(Keys.rpcFile, it) }, enabled = rpc.enabled && !rpc.privateMode)
                SwitchRow(Icons.Rounded.Timer, "Elapsed time", null, rpc.showElapsed, { vm.set(Keys.rpcElapsed, it) }, enabled = rpc.enabled)
                SwitchRow(Icons.Rounded.SmartToy, "Share bot building", "Studio, flows, hosting and kits", rpc.shareBot, { vm.set(Keys.rpcBot, it) }, enabled = rpc.enabled)
                SwitchRow(Icons.Rounded.Bedtime, "Show Idle in the background", null, rpc.keepIdleInBackground, { vm.set(Keys.rpcKeepIdle, it) }, enabled = rpc.enabled)
            }
            Text(
                "Names are never sent for anything private. Pages that show a project use a short, harmless description such as \"5 steps\".",
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted,
            )
            SectionLabel("More")
            SettingsCard {
                SettingsRow(Icons.Rounded.Info, "About BotForge", "What it is and how it fits together", onClick = { Nav.push(Route.About) })
            }
        }
    }
}

@Composable
fun ForgeAboutScreen() {
    PresenceEffect(Unit) { ForgeEvent.About }
    Column(Modifier.fillMaxSize()) {
        ForgeTopBar("About", subtitle = "BotForge", onBack = { Nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ForgeLogo(72.dp)
                Text("BotForge", style = MaterialTheme.typography.headlineMedium)
                Text("Build a Discord bot from your phone. No coding needed, and every feature is a real file you can open.", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
            }
            SectionLabel("How it works")
            SettingsCard {
                SettingsRow(Icons.Rounded.AddCircle, "1. Make a project", "Pick Node.js (TypeScript or JavaScript) or Python")
                SettingsRow(Icons.Rounded.Extension, "2. Add features", "Slash commands, prefix commands and events, built from steps")
                SettingsRow(Icons.Rounded.Palette, "3. Design messages", "Embeds and Components v2 in the Studio")
                SettingsRow(Icons.Rounded.Link, "4. Connect your bot", "Paste the token in Live to see its status and ping")
                SettingsRow(Icons.Rounded.CloudUpload, "5. Host it", "Push to GitHub and let Wispbyte or another host pull it")
            }
            SectionLabel("Good to know")
            SettingsCard {
                SettingsRow(Icons.Rounded.Lock, "Your token stays on this phone", "Stored encrypted. Never written into a project, commit or backup.")
                SettingsRow(Icons.Rounded.Code, "Open code, no lock-in", "Use Edit files to open any project in BloomCode's editor")
                SettingsRow(Icons.Rounded.SwapHoriz, "Two modes, one app", "Switch between BloomCode and BotForge at the top of the Projects page")
            }
        }
    }
}
