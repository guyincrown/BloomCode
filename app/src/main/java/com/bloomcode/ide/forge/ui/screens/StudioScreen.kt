package com.bloomcode.ide.forge.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.forge.data.*
import com.bloomcode.ide.forge.rpc.ForgeEvent
import com.bloomcode.ide.forge.ui.Nav
import com.bloomcode.ide.forge.ui.Route
import com.bloomcode.ide.forge.ui.components.*
import com.bloomcode.ide.forge.ui.theme.Forge
import com.bloomcode.ide.forge.ui.theme.ForgeIcons

/** Creates a starter design inside a project. Its JSON file appears in the project's designs folder. */
fun createDesign(botId: String, kind: DesignKind): Design {
    val d = Design(name = if (kind == DesignKind.Embed) "New embed" else "New layout", kind = kind, botId = botId,
        embed = if (kind == DesignKind.Embed) EmbedSpec(title = "Hello {user}!", description = "Edit me in the Studio.") else EmbedSpec(),
        v2 = if (kind == DesignKind.V2) V2Spec(nodes = listOf(V2Node(type = V2Type.Text, text = "## Hello {user}!\nEdit this layout."), V2Node(type = V2Type.Separator), V2Node(type = V2Type.Button, label = "Click me", customId = "click_me"))) else V2Spec())
    Store.addDesign(d); Prefs.update { it.copy(lastDesignId = d.id) }
    return d
}

/** Studio shows every design of every project; pick a project to focus on one. Designs are the same ones shown in each project's Features tab. */
@Composable
fun StudioScreen() {
    val designs by Store.designs.collectAsState()
    val bots by Store.bots.collectAsState()
    val settings by Prefs.settings.collectAsState()
    var filter by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Design?>(null) }
    val activeFilter = filter?.takeIf { id -> bots.any { it.id == id } }
    val shown = designs.filter { activeFilter == null || it.botId == activeFilter }
    val target = activeFilter ?: settings.lastBotId.takeIf { id -> bots.any { it.id == id } } ?: bots.firstOrNull()?.id
    PresenceEffect(designs.size, bots.size) { ForgeEvent.Studio(bots.size, designs.size) }

    Column(Modifier.fillMaxSize()) {
        ForgeTopBar("Studio", subtitle = "Embeds & Components v2", large = true)
        if (bots.isEmpty()) {
            EmptyState(ForgeIcons.Embed, "Create a project first", "Designs live inside a project, next to its commands. Make a project and its Studio opens up here.", Modifier.padding(top = 32.dp), "Go to projects") { Nav.tab(Route.Bots) }
        } else {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ForgeChip("All", activeFilter == null, { filter = null })
                bots.forEach { b -> ForgeChip(b.name.ifBlank { "Untitled" }, activeFilter == b.id, { filter = b.id }) }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ForgeButton("New embed", { target?.let { Nav.push(Route.Design(createDesign(it, DesignKind.Embed).id)) } }, Modifier.weight(1f), ForgeIcons.Embed)
                ForgeButton("New v2", { target?.let { Nav.push(Route.Design(createDesign(it, DesignKind.V2).id)) } }, Modifier.weight(1f), ForgeIcons.Layout)
            }
            if (shown.isEmpty()) EmptyState(ForgeIcons.Embed, "Nothing designed yet", "Build an embed or a Components v2 layout and preview it in Discord's dark theme with your bot's name and icon. Then use it in any “Send” step.", Modifier.padding(top = 32.dp).revealOnAppear("studio-empty"))
            else LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, NavBarClearance + 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(if (com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW) 0.dp else 12.dp)) {
                items(shown, key = { it.id }) { d ->
                    val owner = bots.firstOrNull { it.id == d.botId }
                    ForgeRow(Modifier.revealOnAppear(d.id), onClick = { Prefs.update { it.copy(lastDesignId = d.id, lastBotId = d.botId) }; Nav.push(Route.Design(d.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            IconBadge(if (d.kind == DesignKind.Embed) ForgeIcons.Embed else ForgeIcons.Layout)
                            Column(Modifier.weight(1f)) {
                                Text(d.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text((if (activeFilter == null && owner != null) owner.name + " · " else "") + designSummary(d), style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            ForgeIconButton(ForgeIcons.Trash, "Delete", { deleting = d }, tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
    deleting?.let { d -> ConfirmDialog("Delete ${d.name}?", "Its file is removed too. Steps that use it will show “Pick a design”.", "Delete", { Store.deleteDesign(d.id); deleting = null }, { deleting = null }, destructive = true) }
}

fun designSummary(d: Design): String =
    if (d.kind == DesignKind.Embed) d.embed.title.ifBlank { d.embed.description }.replace('\n', ' ').take(60).ifBlank { "Empty embed" }
    else "${d.v2.nodes.size} block${if (d.v2.nodes.size == 1) "" else "s"}"
