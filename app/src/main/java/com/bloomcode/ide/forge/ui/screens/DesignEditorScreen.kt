package com.bloomcode.ide.forge.ui.screens

import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.forge.codegen.Payloads
import com.bloomcode.ide.forge.data.*
import com.bloomcode.ide.forge.ui.Actions
import com.bloomcode.ide.forge.rpc.ForgeEvent
import com.bloomcode.ide.forge.ui.ForgeHost
import com.bloomcode.ide.forge.ui.Nav
import com.bloomcode.ide.forge.ui.Route
import com.bloomcode.ide.forge.ui.theme.ForgeIcons
import com.bloomcode.ide.forge.ui.components.*
import com.bloomcode.ide.forge.ui.theme.Forge

private val Palette = listOf(0xFF7A3D, 0x5865F2, 0x57F287, 0xFEE75C, 0xEB459E, 0xED4245, 0x5FD3C4, 0xFFFFFF)

/** Parses what the user typed: "#5865F2" or "5865F2". Null while it is not a complete 6-digit colour yet. */
internal fun parseHexInput(text: String): Int? {
    val t = text.trim().removePrefix("#")
    return if (t.length == 6) t.toIntOrNull(16) else null
}

/**
 * Swatches plus a hex field. The first swatch is "none": embeds keep Discord's default grey bar, Components v2 containers get no accent bar.
 * Type any colour in the field (with or without #) and it applies as soon as it is complete.
 */
@Composable
private fun ColorPicker(color: Int, label: String, noneHint: String, onChange: (Int) -> Unit) {
    // The text is kept locally so a half-typed value is never thrown away; it follows the colour when a swatch is tapped.
    var hex by remember(color) { mutableStateOf(if (color < 0) "" else "%06X".format(color and 0xFFFFFF)) }
    val parsed = parseHexInput(hex)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Forge.colors.muted)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF4E5058))
                .border(if (color < 0) 3.dp else 1.dp, if (color < 0) MaterialTheme.colorScheme.onSurface else Forge.colors.divider, CircleShape)
                .clickable { onChange(NoColor) }, contentAlignment = Alignment.Center) { Icon(ForgeIcons.Ban, "None", Modifier.size(16.dp), tint = Color.White.copy(alpha = 0.8f)) }
            Palette.forEach { c ->
                val sel = color >= 0 && c == (color and 0xFFFFFF)
                Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF000000.toInt() or c))
                    .border(if (sel) 3.dp else 1.dp, if (sel) MaterialTheme.colorScheme.onSurface else Forge.colors.divider, CircleShape)
                    .clickable { onChange(c) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(if (parsed != null) Color(0xFF000000.toInt() or parsed) else Color(0xFF4E5058))
                .border(1.dp, Forge.colors.divider, CircleShape))
            ForgeTextField(
                hex, { v ->
                    val clean = v.removePrefix("#").filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }.take(6).uppercase()
                    hex = clean
                    parseHexInput(clean)?.let { c -> if (c != (color and 0xFFFFFF) || color < 0) onChange(c) }
                },
                "Hex colour", Modifier.weight(1f), placeholder = "5865F2", mono = true,
            )
        }
        if (hex.isNotEmpty() && parsed == null) Text("Type 6 hex digits, like 5865F2 (0-9 and A-F).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        else if (color < 0) Text(noneHint, style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
    }
}

@Composable
fun DesignEditorScreen(id: String) {
    val designs by Store.designs.collectAsState()
    val d = designs.firstOrNull { it.id == id }
    if (d == null) { LaunchedEffect(Unit) { Nav.pop() }; return }
    val ctx = LocalContext.current
    val bots by Store.bots.collectAsState()
    val owner = bots.firstOrNull { it.id == d.botId }
    var rename by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    fun upd(f: (Design) -> Design) = Store.updateDesign(id, f)
    PresenceEffect(d.id, d.name, d.embed.title, d.embed.description, d.v2.nodes.size) {
        ForgeEvent.DesignEdit(owner?.name ?: "Project", owner?.lang ?: Lang.TypeScript, d.kind, d.name, if (d.kind == DesignKind.Embed) d.embed.title.ifBlank { d.embed.description } else d.v2.nodes.firstOrNull { it.type == V2Type.Text }?.text.orEmpty(), d.v2.nodes.size)
    }

    Column(Modifier.fillMaxSize()) {
        ForgeTopBar(d.name, subtitle = (owner?.name?.let { "$it · " } ?: "") + d.kind.label, onBack = { Nav.pop() }, actions = {
            if (d.file.isNotEmpty()) ForgeIconButton(ForgeIcons.FileJson, "Open JSON file", { ForgeHost.openInCode(d.botId, d.file) }, filled = true)
            ForgeIconButton(ForgeIcons.Send, "Send to webhook", { sending = true }, filled = true)
            ForgeIconButton(ForgeIcons.Edit, "Rename", { rename = true }, filled = true)
            ForgeIconButton(ForgeIcons.Copy, "Copy payload", { Actions.copy(ctx, "BotForge design", Payloads.message(d).toString(2)) }, filled = true)
        })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("Live preview · Discord dark theme", Modifier.padding(top = 0.dp))
            DesignPreview(d, owner)
            SectionLabel("Edit")
            if (d.kind == DesignKind.Embed) EmbedForm(d.embed) { e -> upd { it.copy(embed = e) } }
            else V2Form(d.v2) { v -> upd { it.copy(v2 = v) } }
            Text("Placeholders like {user} and {server} are filled in when the bot runs.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
        }
    }
    if (sending) WebhookDialog(id) { sending = false }
    if (rename) InputDialog("Rename design", "Name", d.name, onConfirm = { n -> upd { it.copy(name = n) }; rename = false }, onDismiss = { rename = false })
}

@Composable
private fun EmbedForm(e: EmbedSpec, onChange: (EmbedSpec) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ForgeTextField(e.title, { onChange(e.copy(title = it)) }, "Title")
        ForgeTextField(e.description, { onChange(e.copy(description = it)) }, "Description (supports **bold**, *italic*, `code`)", singleLine = false, minLines = 3)
        ColorPicker(e.color, "Color", "None: Discord's default grey bar.") { onChange(e.copy(color = it)) }
        ForgeTextField(e.author, { onChange(e.copy(author = it)) }, "Author")
        ForgeTextField(e.footer, { onChange(e.copy(footer = it)) }, "Footer")
        ForgeTextField(e.image, { onChange(e.copy(image = it)) }, "Image URL")
        ForgeTextField(e.thumbnail, { onChange(e.copy(thumbnail = it)) }, "Thumbnail URL")
        Text("Fields", style = MaterialTheme.typography.labelMedium, color = Forge.colors.muted)
        e.fields.forEachIndexed { i, f ->
            ForgeCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ForgeTextField(f.name, { v -> onChange(e.copy(fields = e.fields.mapIndexed { j, x -> if (j == i) x.copy(name = v) else x })) }, "Field name")
                    ForgeTextField(f.value, { v -> onChange(e.copy(fields = e.fields.mapIndexed { j, x -> if (j == i) x.copy(value = v) else x })) }, "Field value")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Inline", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        ForgeSwitch(f.inline, { v -> onChange(e.copy(fields = e.fields.mapIndexed { j, x -> if (j == i) x.copy(inline = v) else x })) })
                        ForgeIconButton(ForgeIcons.Trash, "Remove field", { onChange(e.copy(fields = e.fields.filterIndexed { j, _ -> j != i })) }, tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        ForgeButton("Add field", { onChange(e.copy(fields = e.fields + EmbedField("Name", "Value", true))) }, Modifier.fillMaxWidth(), ForgeIcons.Add, secondary = true)
    }
}

@Composable
private fun V2Form(v: V2Spec, onChange: (V2Spec) -> Unit) {
    fun setNode(id: String, f: (V2Node) -> V2Node) = onChange(v.copy(nodes = v.nodes.map { if (it.id == id) f(it) else it }))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ColorPicker(v.accent, "Accent color", "None: no accent bar on the container.") { onChange(v.copy(accent = it)) }
        Text("Blocks inside the container", style = MaterialTheme.typography.labelMedium, color = Forge.colors.muted)
        v.nodes.forEachIndexed { i, n ->
            ForgeCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(n.type.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        ForgeIconButton(ForgeIcons.Up, "Move up", { if (i > 0) onChange(v.copy(nodes = v.nodes.toMutableList().also { it.add(i - 1, it.removeAt(i)) })) }, tint = Forge.colors.muted)
                        ForgeIconButton(ForgeIcons.Down, "Move down", { if (i < v.nodes.lastIndex) onChange(v.copy(nodes = v.nodes.toMutableList().also { it.add(i + 1, it.removeAt(i)) })) }, tint = Forge.colors.muted)
                        ForgeIconButton(ForgeIcons.Trash, "Remove", { onChange(v.copy(nodes = v.nodes.filter { it.id != n.id })) }, tint = MaterialTheme.colorScheme.error)
                    }
                    when (n.type) {
                        V2Type.Text -> ForgeTextField(n.text, { t -> setNode(n.id) { it.copy(text = t) } }, "Text (## heading, **bold**, …)", singleLine = false, minLines = 2)
                        V2Type.Separator -> Text("A thin divider line.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
                        V2Type.Gallery -> ForgeTextField(n.url, { t -> setNode(n.id) { it.copy(url = t) } }, "Image URLs (one per line, up to 10)", singleLine = false, minLines = 2)
                        V2Type.Button -> {
                            ForgeTextField(n.label, { t -> setNode(n.id) { it.copy(label = t) } }, "Label")
                            ChipRow(ButtonStyles, n.style) { s -> setNode(n.id) { it.copy(style = s) } }
                            if (n.style == "link") ForgeTextField(n.url, { t -> setNode(n.id) { it.copy(url = t) } }, "Link URL")
                            else ForgeTextField(n.customId, { t -> setNode(n.id) { it.copy(customId = t.replace(" ", "_")) } }, "Custom ID (use it in an “On Button Click” event)")
                        }
                        V2Type.Select -> {
                            ForgeTextField(n.label, { t -> setNode(n.id) { it.copy(label = t) } }, "Placeholder")
                            ForgeTextField(n.customId, { t -> setNode(n.id) { it.copy(customId = t.replace(" ", "_")) } }, "Custom ID")
                            ForgeTextField(n.options.joinToString("\n"), { t -> setNode(n.id) { it.copy(options = t.split("\n")) } }, "Options (one per line)", singleLine = false, minLines = 3)
                        }
                    }
                }
            }
        }
        ChipRow(V2Type.entries.map { "+ " + it.label }, "") { l ->
            val t = V2Type.entries.first { "+ " + it.label == l }
            val node = V2Node(type = t, text = if (t == V2Type.Text) "New text" else "", label = when (t) { V2Type.Button -> "Button"; V2Type.Select -> "Choose…"; else -> "" },
                customId = if (t == V2Type.Button || t == V2Type.Select) "id_" + newId() else "", options = if (t == V2Type.Select) listOf("Option 1", "Option 2") else emptyList())
            onChange(v.copy(nodes = v.nodes + node))
        }
        Text("Webhooks can only show link buttons. Bots can use every block.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
    }
}
