package com.bloomcode.ide.forge.ui.screens

import com.bloomcode.ide.ui.components.hairline
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.forge.data.*
import com.bloomcode.ide.forge.rpc.ForgeEvent
import com.bloomcode.ide.forge.ui.Nav
import com.bloomcode.ide.forge.ui.Route
import com.bloomcode.ide.forge.ui.components.*
import com.bloomcode.ide.forge.ui.theme.Forge
import com.bloomcode.ide.forge.ui.theme.ForgeIcons

@Composable
fun BotsScreen() {
    val bots by Store.bots.collectAsState()
    var showNew by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Bot?>(null) }
    PresenceEffect(bots.size) { ForgeEvent.Home(bots.size) }

    Column(Modifier.fillMaxSize()) {
        ForgeTopBar("BotForge", subtitle = "Your Discord projects", large = true, leading = { ForgeLogo(38.dp) },
            actions = { ForgeIconButton(ForgeIcons.Add, "New project", { showNew = true }, filled = true) })
        com.bloomcode.ide.ui.components.ModeSwitch(true, { com.bloomcode.ide.forge.ui.ForgeHost.exit() }, Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        if (bots.isNotEmpty()) {
            val designCount by Store.designs.collectAsState()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("projects", bots.size, Modifier.weight(1f))
                Stat("features", bots.sumOf { it.flows.size }, Modifier.weight(1f))
                Stat("designs", designCount.size, Modifier.weight(1f))
            }
        }
        if (bots.isEmpty()) {
            EmptyState(ForgeIcons.Project, "No projects yet", "Create a project, pick Node.js (TypeScript) or Python, and add commands, events and embeds. Every feature is a real file you can open and edit.",
                Modifier.padding(top = 48.dp).revealOnAppear("bots-empty"), "Create your first project") { showNew = true }
        } else {
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = NavBarClearance + 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(if (com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW) 0.dp else 12.dp)) {
                items(bots, key = { it.id }) { bot ->
                    val slash = bot.flows.count { it.kind == FlowKind.Slash }
                    val prefix = bot.flows.count { it.kind == FlowKind.Prefix }
                    val events = bot.flows.count { it.kind == FlowKind.Event }
                    ForgeRow(Modifier.revealOnAppear(bot.id), onClick = { Prefs.update { it.copy(lastBotId = bot.id) }; Nav.push(Route.Bot(bot.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            BotAvatar(bot, 44.dp)
                            Column(Modifier.weight(1f)) {
                                Text(bot.name.ifBlank { "Untitled project" }, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                Text(if (bot.flows.isEmpty()) "${bot.lang.short} · empty"
                                else "${bot.lang.short} · $slash slash · $prefix prefix · $events event${if (events == 1) "" else "s"}",
                                    style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
                            }
                            LangLogo(bot.lang, 22.dp)
                            ForgeIconButton(ForgeIcons.Trash, "Delete project", { deleting = bot }, tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    if (showNew) NewProjectSheet({ showNew = false }) { name, lang, kits ->
        val bot = Bot(name = name, lang = lang, flows = Kits.filter { it.key in kits }.flatMap { it.build() })
        Store.addBot(bot); Prefs.update { it.copy(lastBotId = bot.id) }
        showNew = false; Nav.push(Route.Bot(bot.id))
    }
    deleting?.let { b -> ConfirmDialog("Delete ${b.name}?", "The project, its commands and every file in it will be removed from this phone.", "Delete", { Store.deleteBot(b.id); deleting = null }, { deleting = null }, destructive = true) }
}

@Composable
private fun LangCard(lang: Lang, about: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier.clip(shape).background(if (selected) accent.copy(alpha = 0.16f) else Forge.colors.field)
            .border(if (selected) 2.dp else 0.dp, if (selected) accent else androidx.compose.ui.graphics.Color.Transparent, shape).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LangLogo(lang, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(lang.label, style = MaterialTheme.typography.titleSmall)
            Text(about, style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
        }
    }
}

/** Pick a language, name the project. The project starts empty: files appear as you add features or upload them. */
@Composable
private fun NewProjectSheet(onDismiss: () -> Unit, onCreate: (String, Lang, Set<String>) -> Unit) {
    var kits by remember { mutableStateOf(setOf<String>()) }
    var lang by remember { mutableStateOf(Lang.TypeScript) }
    var name by remember { mutableStateOf("") }
    ForgeSheet(onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("New project", style = MaterialTheme.typography.titleLarge)
            Text("What is the bot written in?", style = MaterialTheme.typography.labelMedium, color = Forge.colors.muted)
            LangCard(Lang.TypeScript, "discord.js 14 · runs with tsx · Node 18+", lang == Lang.TypeScript, { lang = Lang.TypeScript }, Modifier.fillMaxWidth())
            LangCard(Lang.JavaScript, "discord.js 14 · plain Node.js 18+", lang == Lang.JavaScript, { lang = Lang.JavaScript }, Modifier.fillMaxWidth())
            LangCard(Lang.Python, "discord.py 2 · Python 3.10+", lang == Lang.Python, { lang = Lang.Python }, Modifier.fillMaxWidth())
            ForgeTextField(name, { name = it }, "Project name", placeholder = "My awesome bot")
            Text("Start with ready-made features (optional)", style = MaterialTheme.typography.labelMedium, color = Forge.colors.muted)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Kits.forEach { k -> ForgeChip(k.title, k.key in kits, { kits = if (k.key in kits) kits - k.key else kits + k.key }) }
            }
            Text(Kits.filter { it.key in kits }.joinToString(" · ") { it.about }.ifEmpty { "Every kit is plain commands you can change afterwards." }, style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
            ForgeButton("Create project", { if (name.isNotBlank()) onCreate(name.trim(), lang, kits) }, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
        }
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(Forge.colors.field).hairline(RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(value.toString(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Forge.colors.muted)
    }
}
