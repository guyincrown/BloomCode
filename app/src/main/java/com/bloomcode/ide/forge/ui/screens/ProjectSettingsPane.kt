package com.bloomcode.ide.forge.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.forge.data.*
import com.bloomcode.ide.forge.ui.Actions
import com.bloomcode.ide.forge.ui.Nav
import com.bloomcode.ide.forge.ui.components.*
import com.bloomcode.ide.forge.ui.theme.Forge
import com.bloomcode.ide.forge.ui.theme.ForgeIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Project name and bot identity are separate on purpose: the project name is for you (lists, headers),
 * the bot name and icon are what Discord previews show.
 */
@Composable
fun ProjectSettingsPane(bot: Bot) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val name = withContext(Dispatchers.IO) { BotIcons.save(ctx, bot.id, uri) }
            if (name == null) Actions.toast(ctx, "Couldn't read that image")
            else { BotIcons.delete(ctx, bot.icon); Store.updateBot(bot.id) { it.copy(icon = name) } }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 24.dp)) {
        SectionLabel("Project", Modifier.padding(top = 4.dp))
        ForgeTextField(bot.name, { v -> Store.updateBot(bot.id) { it.copy(name = v) } }, "Project name")
        Text("Only you see this. It names the project in BotForge.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted, modifier = Modifier.padding(start = 4.dp, top = 6.dp))

        SectionLabel("Bot identity")
        ForgeCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    BotAvatar(bot, 64.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ForgeChip("Choose image", false, { pick.launch("image/*") }, leading = ForgeIcons.Image)
                            if (bot.icon.isNotEmpty()) ForgeChip("Remove", false, { BotIcons.delete(ctx, bot.icon); Store.updateBot(bot.id) { it.copy(icon = "") } })
                        }
                        Text("Shown in your project list and in every preview.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
                    }
                }
                ForgeTextField(bot.botName, { v -> Store.updateBot(bot.id) { it.copy(botName = v) } }, "Bot name", placeholder = bot.name.ifBlank { "My bot" })
                if (bot.icon.isEmpty()) {
                    Text("Avatar colour", style = MaterialTheme.typography.labelMedium, color = Forge.colors.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BotIcons.Palette.forEach { c ->
                            val sel = BotIcons.colorOf(bot) == c
                            Box(Modifier.size(30.dp).clip(CircleShape).background(Color(0xFF000000.toInt() or c))
                                .border(if (sel) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                .clickable { Store.updateBot(bot.id) { it.copy(iconColor = c) } })
                        }
                    }
                }
            }
        }

        SectionLabel("Bot status")
        ForgeCard {
            val pr = bot.presence
            fun setP(f: (BotPresence) -> BotPresence) = Store.updateBot(bot.id) { it.copy(presence = f(it.presence)) }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusPreview(bot)
                Text("Status", style = MaterialTheme.typography.labelMedium, color = Forge.colors.muted)
                ChipRow { PresenceStatuses.forEach { (k, label) -> ForgeChip(label, pr.status == k, { setP { it.copy(status = k) } }) } }
                Text("Activity", style = MaterialTheme.typography.labelMedium, color = Forge.colors.muted)
                ChipRow { ActivityTypes.forEach { (k, label) -> ForgeChip(label, pr.type == k, { setP { it.copy(type = k) } }) } }
                if (pr.type != "none") ForgeTextField(pr.text, { v -> setP { it.copy(text = v) } }, "Activity text", placeholder = "with commands")
                if (pr.type == "streaming") ForgeTextField(pr.url, { v -> setP { it.copy(url = v) } }, "Stream URL", placeholder = "https://twitch.tv/…")
                ForgeTextField(pr.custom, { v -> setP { it.copy(custom = v) } }, "Custom status", placeholder = "Ready to help")
                Text("Written to presence.json in the project and applied when the bot starts. Edit the file and these fields change too.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
            }
        }

        SectionLabel("Preview")
        DiscordMessageFrame(bot) {
            EmbedPreview(EmbedSpec(title = "Hey, I'm ${bot.displayBotName}!", description = "This is how ${bot.displayBotName} looks in Discord, with the name and icon above.", footer = "Preview"))
        }

        SectionLabel("Commands")
        ForgeTextField(bot.prefix, { v -> Store.updateBot(bot.id) { it.copy(prefix = v.take(3)) } }, "Prefix for text commands")
        Text("Saved to config.json. Change it there and it updates here too.", style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted, modifier = Modifier.padding(start = 4.dp, top = 6.dp))

        SectionLabel("Language")
        SettingsCard {
            SettingsRow(ForgeIcons.Code, bot.lang.label, "Fixed when the project is created")
        }

        Spacer(Modifier.height(20.dp))
        ForgeButton("Delete project", { confirmDelete = true }, Modifier.fillMaxWidth(), ForgeIcons.Trash, destructive = true)
    }

    if (confirmDelete) ConfirmDialog("Delete ${bot.name}?", "The project and every file in it will be removed from this phone.", "Delete",
        { confirmDelete = false; Nav.pop(); Store.deleteBot(bot.id) }, { confirmDelete = false }, destructive = true)
}

@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** How the bot shows up in a Discord member list: avatar with the status dot, name, activity and custom status. */
@Composable
private fun StatusPreview(bot: Bot) {
    val p = bot.presence
    val dot = when (p.status) { "idle" -> 0xFFF0B232; "dnd" -> 0xFFED4245; "invisible" -> 0xFF80848E; else -> 0xFF23A55A }
    val verb = when (p.type) { "playing" -> "Playing "; "streaming" -> "Streaming "; "listening" -> "Listening to "; "watching" -> "Watching "; "competing" -> "Competing in "; else -> "" }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF2B2D31)).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box {
            BotAvatar(bot, 44.dp)
            Box(Modifier.align(Alignment.BottomEnd).size(16.dp).clip(CircleShape).background(Color(0xFF2B2D31)).padding(3.dp).clip(CircleShape).background(Color(dot)))
        }
        Column {
            Text(bot.displayBotName, color = Color.White, style = MaterialTheme.typography.titleSmall)
            if (p.custom.isNotBlank()) Text(p.custom, color = Color(0xFFB5BAC1), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            if (p.type != "none" && p.text.isNotBlank()) Text(verb + p.text, color = Color(0xFFB5BAC1), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            if (p.custom.isBlank() && (p.type == "none" || p.text.isBlank())) Text(PresenceStatuses.first { it.first == p.status }.second, color = Color(0xFFB5BAC1), style = MaterialTheme.typography.bodySmall)
        }
    }
}
