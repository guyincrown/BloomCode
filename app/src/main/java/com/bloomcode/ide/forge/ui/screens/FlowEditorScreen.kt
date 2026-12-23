package com.bloomcode.ide.forge.ui.screens

import com.bloomcode.ide.forge.ui.theme.ForgeIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.forge.data.*
import com.bloomcode.ide.forge.rpc.ForgeEvent
import com.bloomcode.ide.forge.ui.ForgeHost
import com.bloomcode.ide.forge.ui.Nav
import com.bloomcode.ide.forge.ui.Route
import com.bloomcode.ide.forge.ui.components.*
import com.bloomcode.ide.forge.ui.theme.Forge

fun StepType.icon(): ImageVector = when (this) {
    StepType.Permission -> ForgeIcons.Shield; StepType.RoleCheck -> ForgeIcons.Lock; StepType.Cooldown -> ForgeIcons.Timer
    StepType.If -> ForgeIcons.Split; StepType.Send -> ForgeIcons.Chat; StepType.Edit -> ForgeIcons.Edit
    StepType.Embed -> ForgeIcons.Embed; StepType.V2 -> ForgeIcons.Layout; StepType.Dm -> ForgeIcons.Mail
    StepType.AddRole -> ForgeIcons.PersonAdd; StepType.RemoveRole -> ForgeIcons.PersonRemove; StepType.Kick -> ForgeIcons.Exit
    StepType.Ban -> ForgeIcons.Ban; StepType.Timeout -> ForgeIcons.Hourglass; StepType.SetVar -> ForgeIcons.Braces
    StepType.Http -> ForgeIcons.Globe
    StepType.RandomSend -> ForgeIcons.Split; StepType.Wait -> ForgeIcons.Timer
    StepType.React -> ForgeIcons.Add; StepType.DeleteMessage -> ForgeIcons.Trash
}

private fun summary(s: Step, designs: List<Design>): String = when (s.type) {
    StepType.Permission -> s.p("permission")
    StepType.RoleCheck, StepType.AddRole, StepType.RemoveRole -> s.p("role").ifBlank { "Set a role" }
    StepType.Cooldown -> "${s.p("seconds")} seconds"
    StepType.If -> "${s.p("left")} ${s.p("op")} ${s.p("right")}"
    StepType.Send, StepType.Edit, StepType.Dm -> s.p("text").replace('\n', ' ').take(70).ifBlank { "Empty message" }
    StepType.Embed, StepType.V2 -> designs.firstOrNull { it.id == s.p("design") }?.name ?: "Pick a design"
    StepType.Kick, StepType.Ban -> s.p("reason")
    StepType.RandomSend -> "${s.p("lines").lines().count { it.isNotBlank() }} replies"
    StepType.Wait -> "${s.p("seconds")} seconds"
    StepType.React -> s.p("emoji")
    StepType.DeleteMessage -> "The triggering message"
    StepType.Timeout -> "${s.p("minutes")} min"
    StepType.SetVar -> "${s.p("op")} ${s.p("name")} (${s.p("scope")})"
    StepType.Http -> "${s.p("method")} ${s.p("url")}".take(70)
}

/** Opens the "pick a step" and "configure a step" sheets from anywhere in the (recursive) step list. */
@Stable
class SheetHost {
    sealed interface Req
    class Pick(val onAdd: (Step) -> Unit) : Req
    class Configure(val step: Step, val isNew: Boolean, val onSave: (Step) -> Unit) : Req
    var req by mutableStateOf<Req?>(null)
    fun add(onAdd: (Step) -> Unit) { req = Pick(onAdd) }
    fun edit(step: Step, onSave: (Step) -> Unit) { req = Configure(step, false, onSave) }
}

@Composable
fun FlowEditorScreen(botId: String, flowId: String) {
    val bots by Store.bots.collectAsState()
    val allDesigns by Store.designs.collectAsState()
    val designs = allDesigns.filter { it.botId == botId }
    val bot = bots.firstOrNull { it.id == botId }
    val flow = bot?.flows?.firstOrNull { it.id == flowId }
    if (bot == null || flow == null) { LaunchedEffect(Unit) { Nav.pop() }; return }
    LaunchedEffect(flowId) { Prefs.update { it.copy(lastBotId = botId, lastFlowId = flowId) } }
    fun edit(f: (Flow) -> Flow) = Store.updateFlow(botId, flowId, f)
    val host = remember { SheetHost() }
    var optSheet by remember { mutableStateOf<Pair<Int, Opt>?>(null) }
    val mark = when (flow.kind) { FlowKind.Slash -> "/"; FlowKind.Prefix -> bot.prefix; FlowKind.Event -> "" }
    var regen by remember { mutableStateOf(false) }
    PresenceEffect(flow.id, flow.name, flow.event, flow.steps.size, flow.custom) {
        ForgeEvent.Feature(bot.name, bot.lang, flow.kind, if (flow.kind == FlowKind.Event) flow.event.label else mark + flow.name, flow.steps.size, flow.custom)
    }

    Column(Modifier.fillMaxSize()) {
        ForgeTopBar(if (flow.kind == FlowKind.Event) flow.event.label else mark + flow.name, subtitle = bot.name, onBack = { Nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 32.dp)) {
            if (flow.file.isNotEmpty()) {
                SectionLabel("Source file", Modifier.padding(top = 4.dp))
                SettingsCard {
                    SettingsRow(ForgeIcons.FileCode, flow.file, if (flow.custom) "Edited in code · changes here only update the header" else "Kept in sync with this feature · tap to open", onClick = { ForgeHost.openInCode(botId, flow.file) })
                    if (flow.custom) { Divider(); SettingsRow(ForgeIcons.Refresh, "Regenerate code from steps", "Replaces the code you wrote by hand", onClick = { regen = true }) }
                }
            }
            SectionLabel("Trigger", Modifier.padding(top = if (flow.file.isNotEmpty()) 0.dp else 4.dp))
            ForgeCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (flow.kind) {
                        FlowKind.Slash, FlowKind.Prefix -> {
                            ForgeTextField(flow.name, { v -> edit { it.copy(name = v.replace(" ", "-")) } }, if (flow.kind == FlowKind.Slash) "Command name (after /)" else "Command name (after ${bot.prefix})")
                            if (flow.kind == FlowKind.Slash) ForgeTextField(flow.description, { v -> edit { it.copy(description = v) } }, "Description shown in Discord")
                            Text(if (flow.kind == FlowKind.Slash) "Options" else "Arguments (in order)", style = MaterialTheme.typography.labelMedium, color = Forge.colors.muted)
                            flow.options.forEachIndexed { i, o ->
                                SettingsRow(ForgeIcons.Sliders, o.name + if (o.required) " *" else "", o.type + if (o.description.isNotBlank()) " · ${o.description}" else "", onClick = { optSheet = i to o })
                            }
                            ForgeChip("Add option", false, { optSheet = -1 to Opt("option${flow.options.size + 1}", "Describe this option") }, leading = ForgeIcons.Add)
                            if (flow.options.isNotEmpty()) Text("Use them in messages as {opt.${flow.options.first().name}}", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
                        }
                        FlowKind.Event -> {
                            ChipRow(EventType.entries.map { it.label }, flow.event.label) { l -> edit { it.copy(event = EventType.entries.first { e -> e.label == l }) } }
                            if (flow.event == EventType.Component) ForgeTextField(flow.customId, { v -> edit { it.copy(customId = v) } }, "Button / select custom ID (empty = any)")
                            Text(when (flow.event) {
                                EventType.MemberJoin -> "Runs when someone joins the server. Use {user} and {server}."
                                EventType.MemberLeave -> "Runs when someone leaves the server. Send to a channel ID, because DMs usually fail."
                                EventType.Message -> "Runs on every normal message (not bots)."
                                EventType.Component -> "Runs when a button or select menu from a Components v2 design is used."
                            }, style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
                        }
                    }
                }
            }

            SectionLabel("Steps")
            if (flow.steps.isEmpty()) Text("Steps run from top to bottom. Add your first step.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
            StepList(flow.steps, designs, host) { n -> edit { it.copy(steps = n) } }
        }
    }

    when (val r = host.req) {
        is SheetHost.Pick -> ForgeSheet({ host.req = null }) {
            Text("Add a step", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 4.dp))
            Column(Modifier.verticalScroll(rememberScrollState())) {
                StepGroup.entries.forEach { g ->
                    SectionLabel(g.label)
                    SettingsCard {
                        StepType.entries.filter { it.group == g }.forEachIndexed { i, t ->
                            if (i > 0) Divider()
                            SettingsRow(t.icon(), t.label, t.about, onClick = { host.req = SheetHost.Configure(newStep(t), true) { s -> r.onAdd(s) } })
                        }
                    }
                }
            }
        }
        is SheetHost.Configure -> StepConfigSheet(r, designs, botId) { host.req = null }
        null -> {}
    }
    if (regen) ConfirmDialog("Regenerate the code?", "The file is rewritten from the steps. Code you wrote by hand in it is replaced.", "Regenerate", { regen = false; Thread { com.bloomcode.ide.forge.workspace.Sync.regenerate(botId, flowId) }.start() }, { regen = false }, destructive = true)
    optSheet?.let { (idx, o) -> OptionSheet(o, isNew = idx < 0, onSave = { n -> edit { f -> f.copy(options = if (idx < 0) f.options + n else f.options.mapIndexed { i, x -> if (i == idx) n else x }) } }, onDelete = { edit { f -> f.copy(options = f.options.filterIndexed { i, _ -> i != idx }) } }) { optSheet = null } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { ForgeChip(it, it == selected, { onSelect(it) }) }
    }
}

@Composable
private fun StepList(steps: List<Step>, designs: List<Design>, host: SheetHost, onChange: (List<Step>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        steps.forEachIndexed { idx, s ->
            StepCard(s, idx + 1, designs,
                onEdit = { host.edit(s) { u -> onChange(steps.map { if (it.id == s.id) u else it }) } },
                onUp = { if (idx > 0) onChange(steps.toMutableList().also { it.add(idx - 1, it.removeAt(idx)) }) },
                onDown = { if (idx < steps.lastIndex) onChange(steps.toMutableList().also { it.add(idx + 1, it.removeAt(idx)) }) },
                onCopy = { onChange(steps.toMutableList().also { it.add(idx + 1, s.copy(id = newId())) }) },
                onDelete = { onChange(steps.filter { it.id != s.id }) })
            if (s.type == StepType.If) {
                Branch("Then", s.then, designs, host) { n -> onChange(steps.map { if (it.id == s.id) it.copy(then = n) else it }) }
                Branch("Else", s.otherwise, designs, host) { n -> onChange(steps.map { if (it.id == s.id) it.copy(otherwise = n) else it }) }
            }
        }
        ForgeButton("Add step", { host.add { st -> onChange(steps + st) } }, Modifier.fillMaxWidth(), ForgeIcons.Add, secondary = true)
    }
}

@Composable
private fun Branch(label: String, steps: List<Step>, designs: List<Design>, host: SheetHost, onChange: (List<Step>) -> Unit) {
    Row(Modifier.padding(start = 14.dp).height(IntrinsicSize.Min)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)))
        Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Tag(label, color = MaterialTheme.colorScheme.primary)
            StepList(steps, designs, host, onChange)
        }
    }
}

@Composable
private fun StepCard(s: Step, number: Int, designs: List<Design>, onEdit: () -> Unit, onUp: () -> Unit, onDown: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    ForgeCard(onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(s.type.icon())
            Column(Modifier.weight(1f)) {
                Text("$number · ${s.type.label}", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(summary(s, designs), style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted, maxLines = 2)
            }
            Box {
                ForgeIconButton(ForgeIcons.More, "More", { menu = true }, tint = Forge.colors.muted)
                DropdownMenu(menu, { menu = false }, containerColor = Forge.colors.tileHigh, border = if (com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW) androidx.compose.foundation.BorderStroke(1.dp, Forge.colors.chromeOutline) else null) {
                    DropdownMenuItem({ Text("Move up") }, { menu = false; onUp() }, leadingIcon = { androidx.compose.material3.Icon(ForgeIcons.Up, null) })
                    DropdownMenuItem({ Text("Move down") }, { menu = false; onDown() }, leadingIcon = { androidx.compose.material3.Icon(ForgeIcons.Down, null) })
                    DropdownMenuItem({ Text("Duplicate") }, { menu = false; onCopy() }, leadingIcon = { androidx.compose.material3.Icon(ForgeIcons.Copy, null) })
                    DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, { menu = false; onDelete() }, leadingIcon = { androidx.compose.material3.Icon(ForgeIcons.Trash, null, tint = MaterialTheme.colorScheme.error) })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepConfigSheet(r: SheetHost.Configure, designs: List<Design>, botId: String, onClose: () -> Unit) {
    val t = r.step.type
    var params by remember(r) { mutableStateOf(t.fields.associate { it.key to r.step.p(it.key) }) }
    fun set(k: String, v: String) { params = params + (k to v) }
    ForgeSheet(onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBadge(t.icon()); Column { Text((if (r.isNew) "Add " else "Edit ") + t.label, style = MaterialTheme.typography.titleLarge); Text(t.about, style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted) }
            }
            t.fields.forEach { f ->
                when (f.kind) {
                    FieldKind.Text -> ForgeTextField(params[f.key].orEmpty(), { set(f.key, it) }, f.label, placeholder = f.hint)
                    FieldKind.Multiline -> ForgeTextField(params[f.key].orEmpty(), { set(f.key, it) }, f.label, placeholder = f.hint, singleLine = false, minLines = 3)
                    FieldKind.Number -> ForgeTextField(params[f.key].orEmpty(), { set(f.key, it.filter { c -> c.isDigit() || c == '.' }) }, f.label, number = true)
                    FieldKind.Choice -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(f.label, style = MaterialTheme.typography.labelMedium, color = Forge.colors.muted)
                        ChipRow(f.options, params[f.key].orEmpty()) { set(f.key, it) }
                    }
                    FieldKind.Switch -> SwitchRow(ForgeIcons.EyeOff, f.label, null, params[f.key] == "true", { set(f.key, it.toString()) })
                    FieldKind.EmbedDesign, FieldKind.V2Design -> {
                        val kind = if (f.kind == FieldKind.EmbedDesign) DesignKind.Embed else DesignKind.V2
                        val list = designs.filter { it.kind == kind }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(f.label, style = MaterialTheme.typography.labelMedium, color = Forge.colors.muted)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                list.forEach { d -> ForgeChip(d.name, params[f.key] == d.id, { set(f.key, d.id) }) }
                                ForgeChip("New", false, {
                                    val d = Design(name = if (kind == DesignKind.Embed) "New embed" else "New layout", kind = kind, botId = botId); Store.addDesign(d); set(f.key, d.id)
                                }, leading = ForgeIcons.Add)
                            }
                            Text("Designs belong to this project. Edit them later in the Studio tab or the project's Designs list.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
                        }
                    }
                }
            }
            if (t.fields.any { it.kind == FieldKind.Text || it.kind == FieldKind.Multiline })
                Text("Placeholders: {user} {username} {server} {channel} {members} {opt.NAME} {var.NAME} {gvar.NAME} {tmp.NAME}", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
            ForgeButton(if (r.isNew) "Add step" else "Save", { r.onSave(r.step.copy(params = params)); onClose() }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun OptionSheet(o: Opt, isNew: Boolean, onSave: (Opt) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf(o.name) }
    var desc by remember { mutableStateOf(o.description) }
    var type by remember { mutableStateOf(o.type) }
    var required by remember { mutableStateOf(o.required) }
    ForgeSheet(onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (isNew) "Add option" else "Edit option", style = MaterialTheme.typography.titleLarge)
            ForgeTextField(name, { name = it.lowercase().replace(" ", "_") }, "Name")
            ForgeTextField(desc, { desc = it }, "Description")
            ChipRow(listOf("string", "integer", "boolean", "user", "role", "channel"), type) { type = it }
            SwitchRow(ForgeIcons.Required, "Required", null, required, { required = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isNew) ForgeButton("Delete", { onDelete(); onClose() }, Modifier.weight(1f), destructive = true)
                ForgeButton("Save", { if (name.isNotBlank()) { onSave(Opt(name, desc, type, required)); onClose() } }, Modifier.weight(1f))
            }
        }
    }
}
