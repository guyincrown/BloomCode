package com.bloomcode.ide.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bloomcode.ide.forge.data.BotPresence
import com.bloomcode.ide.forge.data.Store
import com.bloomcode.ide.forge.workspace.Deploy
import com.bloomcode.ide.hub.BotViewModel
import com.bloomcode.ide.hub.DiscordApi
import com.bloomcode.ide.hub.LiveState
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

// =============================================================================================================== Bot page

/** Hub > Bot: connect a bot with its token, watch it, and change its status. */
@Composable
fun BotSection(vm: IdeViewModel, inset: Dp) {
    val profileId by vm.c.profiles.activeId.collectAsState()
    val bv: BotViewModel = viewModel(key = "bot-$profileId")
    val bots by Store.bots.collectAsState()
    val cur = bv.current
    val live = cur?.let { bv.live[it.id] }
    var token by rememberSaveable { mutableStateOf("") }
    var adding by rememberSaveable { mutableStateOf(false) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    val clip = LocalClipboardManager.current

    // Fresh status now, then every 30 s while the page is open.
    LaunchedEffect(cur?.id) {
        while (cur != null) { bv.refresh(cur.id); delay(30_000) }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = inset + 24.dp)) {
        if (cur == null || adding) {
            ConnectCard(bv, token, { token = it }, onDone = { token = ""; adding = false })
            if (cur != null) BloomButton("Cancel", { adding = false; token = ""; bv.clearError() }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), secondary = true)
            return@Column
        }

        // Connected bots
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            bv.conns.forEach { b -> BloomChip(b.name, b.id == cur.id, { bv.select(b.id) }, leading = Icons.Rounded.SmartToy) }
            BloomChip("Add bot", false, { adding = true }, leading = Icons.Rounded.Add)
        }

        // Live card
        val state = live?.state ?: LiveState.Checking
        val dot = when (state) {
            LiveState.Live -> Color(0xFF23A55A); LiveState.Checking -> Bloom.colors.warning
            LiveState.Limited -> Bloom.colors.warning; else -> MaterialTheme.colorScheme.error
        }
        val title = when (state) {
            LiveState.Live -> "Connected"; LiveState.Checking -> "Checking..."; LiveState.BadToken -> "Token no longer works"
            LiveState.Offline -> "You are offline"; LiveState.Limited -> "Discord asked us to slow down"; LiveState.Error -> "Could not reach Discord"
        }
        SettingsCard(Modifier.padding(top = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(0.25f, 0.9f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "p")
                    Box(Modifier.size(20.dp).clip(CircleShape).background(dot.copy(alpha = if (state == LiveState.Live || state == LiveState.Checking) pulse * 0.45f else 0.2f)))
                    Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(live?.info?.name ?: cur.name, style = MaterialTheme.typography.titleMedium)
                    Text(live?.message ?: title, style = MaterialTheme.typography.bodySmall, color = if (state == LiveState.Live) Bloom.colors.muted else dot)
                }
                BloomIconButton(Icons.Rounded.Refresh, "Refresh", { bv.refresh(cur.id) })
            }
            val info = live?.info
            if (info == null && state == LiveState.Checking) {
                Skeleton(true, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), 40.dp) { }
                Skeleton(true, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), 40.dp) { }
            }
            if (info != null) {
                StatRow("Ping", live.ping?.let { "$it ms" } ?: "n/a", "Discord API", live.authMs?.let { "$it ms" } ?: "n/a")
                StatRow("Servers", info.guildCount.toString(), "Commands", info.commandCount.toString())
                StatRow("Public bot", if (info.publicBot) "Yes" else "No", "Owner", info.ownerName.ifBlank { "n/a" })
                StatRow("Message Content", if (info.messageContentIntent) "On" else "Off", "Server Members", if (info.membersIntent) "On" else "Off")
            }
        }
        Text(
            "Discord does not tell apps whether a bot's program is running. Connected means the token is valid and Discord answers. " +
                "The bot's own status (online, idle...) shows on Discord once it is hosted.",
            Modifier.padding(horizontal = 24.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted,
        )

        // Servers
        live?.info?.guilds?.takeIf { it.isNotEmpty() }?.let { gs ->
            SectionLabel("Servers")
            SettingsCard {
                gs.take(12).forEach { g ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Bloom.colors.muted.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                            // The first letter stays visible when the server has no icon.
                            Text(g.name.take(1), style = MaterialTheme.typography.titleMedium)
                            g.iconUrl?.let { coil.compose.AsyncImage(it, null, Modifier.fillMaxSize()) }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(g.name, style = MaterialTheme.typography.titleSmall)
                            if (g.members > 0) Text("${g.members} members", style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                        }
                    }
                }
            }
        }

        // Invite
        SectionLabel("Invite link")
        var perms by rememberSaveable { mutableStateOf(0) }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BloomChip("No permissions", perms == 0, { perms = 0 })
            BloomChip("Moderation", perms == 1, { perms = 1 })
            BloomChip("Admin", perms == 2, { perms = 2 })
        }
        val bits = when (perms) { 1 -> DiscordApi.MODERATION_PERMISSIONS; 2 -> 8L; else -> 0L }
        SettingsCard(Modifier.padding(top = 8.dp)) {
            SettingsRow(Icons.Rounded.ContentCopy, "Copy invite link", "Opens Discord's add-bot screen", onClick = { clip.setText(AnnotatedString(DiscordApi.inviteUrl(cur.id, bits))) })
        }

        // Status
        SectionLabel("Bot status")
        StatusEditor(vm, bv, bots)

        SectionLabel("Danger zone")
        SettingsCard { SettingsRow(Icons.Rounded.LinkOff, "Disconnect this bot", "Removes the saved token from this phone", onClick = { confirmDisconnect = true }, destructive = true) }
    }
    if (confirmDisconnect && cur != null) BloomSheet({ confirmDisconnect = false }) {
        Text("Disconnect ${cur.name}?", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        Text("The token is deleted from this phone. The bot itself is not changed.", Modifier.padding(horizontal = 20.dp), color = Bloom.colors.muted)
        HoldToConfirmButton("Hold to disconnect", { confirmDisconnect = false; bv.disconnect(cur.id) }, Modifier.padding(20.dp))
    }
}

@Composable
private fun StatRow(a: String, av: String, b: String, bv: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.weight(1f)) { Text(a, style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted); Text(av, style = MaterialTheme.typography.titleSmall) }
        Column(Modifier.weight(1f)) { Text(b, style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted); Text(bv, style = MaterialTheme.typography.titleSmall) }
    }
}

@Composable
private fun ConnectCard(bv: BotViewModel, token: String, onToken: (String) -> Unit, onDone: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Connect your bot", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Paste the bot token from the Discord Developer Portal (Bot > Reset Token). It is checked with Discord first, then stored encrypted on this phone. " +
                "It is never put in a project, a commit or a backup.",
            style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted,
        )
        BloomTextField(token, onToken, placeholder = "Bot token", secret = true, leading = Icons.Rounded.Key, error = bv.error != null)
        bv.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        ProgressButton("Connect", bv.busy, { bv.connect(token, onDone) }, enabled = token.isNotBlank(), busyLabel = "Checking with Discord...")
    }
}

/** Status and activity of the bot, written into the linked BotForge project and optionally pushed to GitHub. */
@Composable
private fun StatusEditor(vm: IdeViewModel, bv: BotViewModel, bots: List<com.bloomcode.ide.forge.data.Bot>) {
    val cur = bv.current ?: return
    val project = bots.firstOrNull { it.id == cur.project }
    var picking by remember { mutableStateOf(false) }
    if (project == null) {
        SettingsCard {
            SettingsRow(Icons.Rounded.Link, "Link a BotForge project", "Its status is saved in that project's presence.json", onClick = { picking = true })
        }
        if (picking) BloomSheet({ picking = false }) {
            Text("Pick a project", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            if (bots.isEmpty()) Text("No BotForge projects yet. Make one from the BotForge mode first.", Modifier.padding(20.dp), color = Bloom.colors.muted)
            SettingsCard { bots.forEach { b -> SettingsRow(Icons.Rounded.SmartToy, b.name, null, onClick = { bv.linkProject(cur.id, b.id); picking = false }) } }
            Spacer(Modifier.height(16.dp))
        }
        return
    }
    var draft by remember(project.id, project.presence) { mutableStateOf(project.presence) }
    val dirty = draft != project.presence
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf<String?>(null) }
    var pushing by remember { mutableStateOf(false) }

    SettingsCard {
        SettingsRow(Icons.Rounded.SmartToy, project.name, "Linked project", trailing = { BloomChip("Change", false, { bv.linkProject(cur.id, "") }) })
    }
    Spacer(Modifier.height(8.dp))
    SettingsCard { DiscordStatusPicker(draft.status, { draft = draft.copy(status = it) }) }
    Spacer(Modifier.height(8.dp))
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("none" to "None", "playing" to "Playing", "watching" to "Watching", "listening" to "Listening").forEach { (k, l) ->
                BloomChip(l, draft.type == k, { draft = draft.copy(type = k) })
            }
        }
        if (draft.type != "none") BloomTextField(draft.text, { draft = draft.copy(text = it.take(128)) }, placeholder = "Activity text, e.g. with commands")
        BloomTextField(draft.custom, { draft = draft.copy(custom = it.take(128)) }, placeholder = "Custom status (optional)", leading = Icons.Rounded.EditNote)
        BloomButton("Save", { Store.updateBot(project.id) { it.copy(presence = draft) }; msg = "Saved in ${project.name}." }, enabled = dirty, icon = Icons.Rounded.Check)
        if (project.deploy.linked) {
            ProgressButton("Save and push to GitHub", pushing, {
                Store.updateBot(project.id) { it.copy(presence = draft) }
                pushing = true
                Deploy.pushAsync(project.id, "Update bot status") { r -> pushing = false; msg = r.message }
            }, busyLabel = "Pushing to GitHub...")
        } else Text("Link a GitHub repository on the Server page to push status changes to your host.", style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted) }
    }
}

// ============================================================================================================ Server page

/** Hub > Server: connect each BotForge project to a GitHub repository so a host such as Wispbyte picks changes up. */
@Composable
fun ServerSection(vm: IdeViewModel, inset: Dp) {
    val bots by Store.bots.collectAsState()
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf<String?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    val pendingCount = remember { mutableStateMapOf<String, Int>() }
    LaunchedEffect(bots) {
        withContext(Dispatchers.IO) { bots.filter { it.deploy.linked }.forEach { b -> pendingCount[b.id] = Deploy.pending(b.id) } }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = inset + 24.dp)) {
        Text("Host your bot", Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp), style = MaterialTheme.typography.headlineSmall)
        Text(
            "Link a project to a GitHub repository. Every time you change a file here (a custom status, a command), push it and your host updates from GitHub. " +
                ".env and data.json are never pushed.",
            Modifier.padding(horizontal = 24.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted,
        )
        if (bots.isEmpty()) EmptyState(Icons.Rounded.Dns, "No projects yet", "Make a bot in BotForge mode, then come back to host it.", Modifier.padding(top = 24.dp))
        bots.forEach { b ->
            val d = b.deploy
            SectionLabel(b.name)
            SettingsCard {
                if (!d.linked) {
                    SettingsRow(Icons.Rounded.Link, "Link a GitHub repository", "Pick one or create a private one", onClick = { picking = b.id })
                } else {
                    SettingsRow(Icons.Rounded.Folder, d.repo, "Branch ${d.branch}", trailing = { BloomChip("Unlink", false, { Deploy.unlink(b.id) }) })
                    val n = pendingCount[b.id] ?: 0
                    SettingsRow(
                        Icons.Rounded.CloudUpload, if (busy == b.id) "Pushing..." else "Push now",
                        if (n == 0) "Everything is pushed" else "$n file" + (if (n == 1) "" else "s") + " to push",
                        onClick = if (busy == null) ({
                            busy = b.id
                            Deploy.pushAsync(b.id) { r -> busy = null; toast = r.message; scope.launch { pendingCount[b.id] = withContext(Dispatchers.IO) { Deploy.pending(b.id) } } }
                        }) else null,
                    )
                    SwitchRow(Icons.Rounded.Sync, "Push automatically", "About 20 seconds after you stop editing", d.auto, { Deploy.setAuto(b.id, it) })
                    if (d.lastResult.isNotBlank()) SettingsRow(Icons.Rounded.Info, "Last push", d.lastResult)
                }
            }
        }
        toast?.let { Text(it, Modifier.padding(horizontal = 24.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium) }

        SectionLabel("Wispbyte (or any GitHub host)")
        SettingsCard {
            SettingsRow(Icons.Rounded.Link, "Link the repository in your host", "In the host's panel, connect the same GitHub repository and branch")
            SettingsRow(Icons.Rounded.Key, "Add the token there", "Set DISCORD_TOKEN in the host's environment. BotForge never pushes it.")
            SettingsRow(Icons.Rounded.CloudUpload, "Push from here", "The host pulls the new files. New projects also reload the bot status by themselves within about 5 seconds.")
        }
    }
    picking?.let { id -> RepoPicker(id, { picking = null }) { toast = it } }
}

@Composable
private fun RepoPicker(botId: String, onDismiss: () -> Unit, onMessage: (String) -> Unit) {
    var repos by remember { mutableStateOf<List<Deploy.RepoChoice>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(Store.bot(botId)?.name.orEmpty()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        try { repos = withContext(Dispatchers.IO) { Deploy.repos() } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = com.bloomcode.ide.hub.GhHttp.friendly(e); repos = emptyList() }
    }
    BloomSheet(onDismiss) {
        Text("Pick a repository", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        error?.let { Text(it, Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.error) }
        Column(Modifier.padding(horizontal = 4.dp)) {
            BloomTextField(name, { name = it }, Modifier.padding(horizontal = 16.dp), placeholder = "New repository name")
            BloomButton(if (creating) "Creating..." else "Create a private repository", {
                creating = true; error = null
                scope.launch {
                    try {
                        val r = withContext(Dispatchers.IO) { Deploy.createRepo(name) }
                        Deploy.link(botId, r); onMessage("Linked ${r.fullName}. Push to upload your files."); onDismiss()
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = com.bloomcode.ide.hub.GhHttp.friendly(e) } finally { creating = false }
                }
            }, Modifier.padding(16.dp), enabled = !creating && name.isNotBlank(), icon = Icons.Rounded.Add)
        }
        SectionLabel("Or use one you have")
        if (repos == null) LoadingState(Modifier.height(80.dp))
        else SettingsCard {
            repos!!.take(40).forEach { r ->
                SettingsRow(if (r.isPrivate) Icons.Rounded.Lock else Icons.Rounded.Public, r.fullName, "Branch ${r.branch}", onClick = {
                    Deploy.link(botId, r); onMessage("Linked ${r.fullName}."); onDismiss()
                })
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
