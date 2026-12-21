package com.bloomcode.ide.forge.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.forge.data.*
import com.bloomcode.ide.forge.rpc.ForgeEvent
import com.bloomcode.ide.forge.rpc.RpcManager
import com.bloomcode.ide.forge.ui.Actions
import com.bloomcode.ide.forge.ui.ForgeHost
import com.bloomcode.ide.forge.ui.Nav
import com.bloomcode.ide.forge.ui.ProjectUi
import com.bloomcode.ide.forge.ui.Route
import com.bloomcode.ide.forge.ui.components.*
import com.bloomcode.ide.forge.ui.theme.Forge
import com.bloomcode.ide.forge.ui.theme.ForgeIcons
import com.bloomcode.ide.forge.workspace.Sync
import com.bloomcode.ide.forge.workspace.Workspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Tabs = listOf("Features", "Settings")

private fun collectVars(steps: List<Step>, out: MutableSet<String>) {
    for (s in steps) {
        if (s.type == StepType.SetVar) out.add("${s.p("name")} (${s.p("scope")})")
        collectVars(s.then, out); collectVars(s.otherwise, out)
    }
}

/** A project: Features (commands, events, designs) and Settings (name, bot name, icon). Files are edited in BloomCode's own editor. */
@Composable
fun ProjectScreen(botId: String) {
    val bots by Store.bots.collectAsState()
    val bot = bots.firstOrNull { it.id == botId }
    if (bot == null) { LaunchedEffect(Unit) { Nav.pop() }; return }
    var tab by remember { mutableIntStateOf(ProjectUi.tab[botId] ?: 0) }
    // Opening a project reads its files back in, so anything added or changed outside the app shows up as features.
    LaunchedEffect(botId) { withContext(Dispatchers.IO) { Sync.reconcile(botId) } }
    PresenceEffect(bot.name, bot.botName, tab, bot.flows.size) { ForgeEvent.Project(bot.name, bot.lang, Tabs[tab], bot.flows.size, 0) }

    Column(Modifier.fillMaxSize()) {
        ForgeTopBar(bot.name.ifBlank { "Untitled project" }, subtitle = bot.lang.label, onBack = { Nav.pop() }, badge = { BotAvatar(bot, 34.dp) }, actions = { LangLogo(bot.lang, 28.dp, Modifier.padding(end = 12.dp)) })
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tabs.forEachIndexed { i, t -> ForgeChip(t, tab == i, { tab = i; ProjectUi.tab[botId] = i }, Modifier.weight(1f)) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                0 -> FeaturesPane(bot)
                else -> ProjectSettingsPane(bot)
            }
        }
    }
}

@Composable
private fun FeaturesPane(bot: Bot) {
    val ctx = LocalContext.current
    val designs by Store.designs.collectAsState()
    val mine = designs.filter { it.botId == bot.id }
    var newKind by remember { mutableStateOf<FlowKind?>(null) }
    var deleting by remember { mutableStateOf<Flow?>(null) }
    var hosting by remember { mutableStateOf(false) }
    val vars = remember(bot) { sortedSetOf<String>().also { set -> bot.flows.forEach { collectVars(it.steps, set) } } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 24.dp)) {
        FlowSection("Slash commands", "/", FlowKind.Slash, bot, onAdd = { newKind = FlowKind.Slash }, onDelete = { deleting = it })
        FlowSection("Prefix commands", bot.prefix, FlowKind.Prefix, bot, onAdd = { newKind = FlowKind.Prefix }, onDelete = { deleting = it })
        FlowSection("Events", "", FlowKind.Event, bot, onAdd = { newKind = FlowKind.Event }, onDelete = { deleting = it })

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Designs", Modifier.weight(1f))
            ForgeChip("Embed", false, { Nav.push(Route.Design(createDesign(bot.id, DesignKind.Embed).id)) }, leading = ForgeIcons.Add)
            Spacer(Modifier.width(6.dp))
            ForgeChip("Layout", false, { Nav.push(Route.Design(createDesign(bot.id, DesignKind.V2).id)) }, leading = ForgeIcons.Add)
        }
        if (mine.isEmpty()) Text("Embeds and Components v2 layouts for this project. They are saved as JSON in the designs folder.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted, modifier = Modifier.padding(horizontal = 4.dp))
        else SettingsCard {
            mine.forEachIndexed { i, d ->
                if (i > 0) Divider()
                SettingsRow(if (d.kind == DesignKind.Embed) ForgeIcons.Embed else ForgeIcons.Layout, d.name, d.kind.label + if (d.file.isNotEmpty()) " · ${d.file}" else "",
                    onClick = { Prefs.update { it.copy(lastDesignId = d.id) }; Nav.push(Route.Design(d.id)) })
            }
        }

        SectionLabel("Variables")
        if (vars.isEmpty()) Text("Add a “Set variable” step (points, warnings, welcome counts…) and it shows up here. No database needed.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted, modifier = Modifier.padding(horizontal = 4.dp))
        else FlowTags(vars.toList())

        SectionLabel("Run & export")
        SettingsCard {
            SettingsRow(ForgeIcons.FileCode, "Edit files", "Opens this project in BloomCode's code editor", onClick = { ForgeHost.openInCode(bot.id, null) })
            Divider()
            SettingsRow(ForgeIcons.Terminal, "Run in terminal", "Adds the starter files, then opens BloomCode's terminal", onClick = {
                val added = try { Workspace.addStarterFiles(bot) } catch (_: Exception) { 0 }
                Actions.toast(ctx, if (added > 0) "Added $added starter files. Put your bot token in .env, then npm install and npm start." else "Starter files are already there.")
                ForgeHost.openTerminal(bot.id)
            })
            Divider()
            SettingsRow(ForgeIcons.Upload, "Host your bot", "Wispbyte, another panel or a VPS · ZIP, startup command and steps", onClick = { RpcManager.post(ForgeEvent.Hosting(bot.name, bot.lang)); hosting = true })
            Divider()
            SettingsRow(ForgeIcons.Share, "Export project (.zip)", if (bot.lang == Lang.Python) "Python 3.10+, discord.py 2 · starter files added · token stays out" else "Node 18+, discord.js 14.19+ · starter files added · token stays out", onClick = {
                RpcManager.post(ForgeEvent.Exporting(bot.name, bot.lang)); Actions.shareZip(ctx, bot)
            })
        }
    }

    if (hosting) HostSheet(bot) { hosting = false }
    newKind?.let { kind ->
        if (kind == FlowKind.Event) ForgeSheet({ newKind = null }) {
            Text("Pick an event", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 12.dp))
            EventType.entries.forEach { e ->
                SettingsRow(ForgeIcons.Bolt, e.label, null, onClick = {
                    val f = Flow(name = e.label.removePrefix("On ").lowercase(), kind = FlowKind.Event, event = e)
                    Store.addFlow(bot.id, f); newKind = null; Nav.push(Route.Flow(bot.id, f.id))
                })
            }
        } else InputDialog(if (kind == FlowKind.Slash) "New slash command" else "New prefix command", "Command name (no / or !)", onConfirm = { n ->
            val f = Flow(name = n.removePrefix("/").removePrefix("!"), kind = kind, description = if (kind == FlowKind.Slash) "Describe $n" else "")
            Store.addFlow(bot.id, f); newKind = null; Nav.push(Route.Flow(bot.id, f.id))
        }, onDismiss = { newKind = null })
    }
    deleting?.let { f -> ConfirmDialog("Delete ${f.name}?", "This feature, its steps and its file will be removed.", "Delete", { Store.deleteFlow(bot.id, f.id); deleting = null }, { deleting = null }, destructive = true) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowTags(items: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
        items.forEach { Tag(it, color = MaterialTheme.colorScheme.primary) }
    }
}

@Composable
private fun FlowSection(title: String, mark: String, kind: FlowKind, bot: Bot, onAdd: () -> Unit, onDelete: (Flow) -> Unit) {
    val flows = bot.flows.filter { it.kind == kind }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionLabel(title, Modifier.weight(1f))
        ForgeChip("Add", false, onAdd, leading = ForgeIcons.Add)
    }
    if (flows.isEmpty()) {
        Text("Nothing here yet.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted, modifier = Modifier.padding(horizontal = 4.dp))
    } else SettingsCard {
        flows.forEachIndexed { i, f ->
            if (i > 0) Divider()
            val icon = when (kind) { FlowKind.Slash -> ForgeIcons.Code; FlowKind.Prefix -> ForgeIcons.Hash; FlowKind.Event -> ForgeIcons.Bolt }
            val label = if (kind == FlowKind.Event) f.event.label else mark + f.name
            val sub = buildString {
                append("${f.steps.size} step${if (f.steps.size == 1) "" else "s"}")
                if (f.custom) append(" · edited in code")
                if (f.description.isNotBlank() && kind == FlowKind.Slash) append(" · ${f.description}")
            }
            SettingsRow(icon, label, sub,
                onClick = { Prefs.update { it.copy(lastBotId = bot.id, lastFlowId = f.id) }; Nav.push(Route.Flow(bot.id, f.id)) },
                trailing = { ForgeIconButton(ForgeIcons.Trash, "Delete", { onDelete(f) }, tint = MaterialTheme.colorScheme.error) })
        }
    }
}
