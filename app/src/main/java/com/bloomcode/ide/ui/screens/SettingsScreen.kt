package com.bloomcode.ide.ui.screens

import androidx.compose.ui.graphics.graphicsLayer
import com.bloomcode.ide.ui.components.hairline
import com.bloomcode.ide.data.AppUiStyle
import com.bloomcode.ide.BuildConfig
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.data.AppSettings
import com.bloomcode.ide.data.Keys
import com.bloomcode.ide.editor.Language
import com.bloomcode.ide.rpc.RpcActivity
import com.bloomcode.ide.rpc.RpcManager
import com.bloomcode.ide.rpc.RpcStatus
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Accents
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.BloomShape
import com.bloomcode.ide.ui.theme.LocalIsDark
import java.io.File

@Composable
fun SettingsScreen(vm: IdeViewModel, bottomInset: Dp) {
    val s by vm.settings.collectAsState()
    val ctx = LocalContext.current
    var page by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf(RpcManager.status) }
    var shown by remember { mutableStateOf<RpcActivity?>(null) }
    DisposableEffect(Unit) { RpcManager.setStatusListener { st, a -> status = st; shown = a }; onDispose { RpcManager.setStatusListener(null) } }
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val dir = File(ctx.filesDir, "fonts").apply { mkdirs() }
            // A new file name per import: the editor caches fonts by path, so reusing one name would keep showing the old font.
            val out = File(dir, "custom-${System.currentTimeMillis()}.ttf")
            try {
                ctx.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
                android.graphics.Typeface.createFromFile(out) // throws if not a font
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { out.delete(); throw e }
            dir.listFiles()?.filter { it.name.startsWith("custom") && it != out }?.forEach { it.delete() }
            vm.set(Keys.customFontPath, out.absolutePath); vm.set(Keys.editorFont, 2); vm.toast("Font imported")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { vm.toast("That file is not a usable font") }
    }

    if (page != null) {
        BackHandlerCompat { page = null }
        Column(Modifier.fillMaxSize()) {
            BloomTopBar(when (page) { "rpc" -> "Rich Presence"; "languages" -> "Languages"; "about" -> "About"; else -> "Settings" }, onBack = { page = null })
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = bottomInset + 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (page) {
                    "rpc" -> RpcPage(vm, s, status, shown)
                    "languages" -> LanguagesPage()
                    else -> AboutPage()
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val streak = remember { com.bloomcode.ide.ui.components.dailyStreak(ctx) }
        val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
        BloomTopBar("Settings", actions = { if (newUi) com.bloomcode.ide.ui.components.StreakPill(streak) })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = bottomInset + 16.dp)) {
            SectionLabel("Profile")
            SettingsCard {
                val profiles by vm.c.profiles.profiles.collectAsState()
                val activeId by vm.c.profiles.activeId.collectAsState()
                val me = profiles.firstOrNull { it.id == activeId } ?: profiles.first()
                SettingsRow(Icons.Rounded.AccountCircle, me.name, if (me.googleEmail.isEmpty()) "Local profile. Tap to manage profiles, sign in and backups." else me.googleEmail,
                    onClick = { com.bloomcode.ide.hub.HubNav.request.value = com.bloomcode.ide.hub.NavRequest("profile", null, null) },
                    leading = { ProfileAvatar(me, 36.dp) })
            }
            SectionLabel("Appearance")
            SettingsCard(Modifier.padding(horizontal = 16.dp)) {
                val dark = LocalIsDark.current
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("UI Style", style = MaterialTheme.typography.labelLarge, color = Bloom.colors.muted)
                    var restart by remember { mutableStateOf(false) }
                    val host = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
                    LaunchedEffect(restart) { if (restart) { kotlinx.coroutines.delay(400); restart = false; host?.recreate() } }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BloomChip("Old UI", s.uiStyle == AppUiStyle.OLD, { if (s.uiStyle != AppUiStyle.OLD) { vm.set(Keys.uiStyle, AppUiStyle.OLD.name); restart = true } })
                        BloomChip("New UI", s.uiStyle == AppUiStyle.NEW, { if (s.uiStyle != AppUiStyle.NEW) { vm.set(Keys.uiStyle, AppUiStyle.NEW.name); restart = true } })
                    }
                    Text("Theme", style = MaterialTheme.typography.labelLarge, color = Bloom.colors.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("System", "Dark", "Light").forEachIndexed { i, l -> BloomChip(l, s.themeMode == i, { vm.set(Keys.themeMode, i) }) }
                    }
                    Text("Accent · ${Accents[s.accent.coerceIn(0, Accents.lastIndex)].name}", style = MaterialTheme.typography.labelLarge, color = Bloom.colors.muted)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Accents.forEachIndexed { i, a ->
                            val c = if (dark) a.dark else a.light
                            val picked = s.accent == i
                            val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
                            val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                            val pop by androidx.compose.animation.core.animateFloatAsState(if (newUi && picked) 1.14f else 1f,
                                if (s.animations) com.bloomcode.ide.ui.components.BloomMotion.Bouncy else androidx.compose.animation.core.snap(), label = "accent")
                            Box(
                                Modifier.size(40.dp).graphicsLayer { scaleX = pop; scaleY = pop }.clip(CircleShape).background(c)
                                    .then(if (picked) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                    .clickable {
                                        if (newUi && s.haptics) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                        vm.set(Keys.accent, i)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (picked) Icon(Icons.Rounded.Check, a.name, tint = if (dark) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White)
                            }
                        }
                    }
                }
                SwitchRow(Icons.Rounded.DarkMode, "Black background", if (dark) "Pure black canvas in the dark theme; off gives a dark grey one" else "Dark theme only", s.amoled, { vm.set(Keys.amoled, it) }, enabled = dark)
                SwitchRow(Icons.Rounded.Animation, "Animations", "Theme colour fades, press bounce and screen transitions", s.animations, { vm.set(Keys.animations, it) })
                SwitchRow(Icons.Rounded.Vibration, "Haptics", "A light vibration when you tap buttons, chips and switches", s.haptics, { vm.set(Keys.haptics, it) })
                SwitchRow(Icons.Rounded.AcUnit, "Christmas theme", "Red accent, snow and lights from 1 December to 6 January", s.christmas, { vm.set(Keys.christmas, it) })
            }
            SectionLabel("Editor")
            SettingsCard(Modifier.padding(horizontal = 16.dp)) {
                StepperRow(Icons.Rounded.FormatSize, "Font size", s.fontSize, 10..28, "Editor text size in sp; the terminal follows it") { vm.set(Keys.fontSize, it) }
                EditorPreview(s)
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Font", style = MaterialTheme.typography.labelLarge, color = Bloom.colors.muted)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BloomChip("Monospace", s.editorFont == 0, { vm.set(Keys.editorFont, 0) })
                        BloomChip("Serif mono", s.editorFont == 1, { vm.set(Keys.editorFont, 1) })
                        BloomChip(if (s.customFontPath.isNotEmpty()) "Custom" else "Import .ttf", s.editorFont == 2, {
                            if (s.customFontPath.isNotEmpty() && File(s.customFontPath).exists()) vm.set(Keys.editorFont, 2) else fontPicker.launch(arrayOf("*/*"))
                        })
                        if (s.customFontPath.isNotEmpty()) BloomChip("Replace", false, { fontPicker.launch(arrayOf("*/*")) })
                    }
                }
                StepperRow(Icons.Rounded.KeyboardTab, "Tab size", s.tabSize, 2..8, "Spaces added by Tab, auto-indent and Format") { vm.set(Keys.tabSize, it) }
                SwitchRow(Icons.Rounded.SpaceBar, "Indent with spaces", "Off inserts a real tab character instead", s.useSpaces, { vm.set(Keys.useSpaces, it) })
                SwitchRow(Icons.Rounded.FormatListNumbered, "Line numbers", "Show the number gutter beside the code", s.lineNumbers, { vm.set(Keys.lineNumbers, it) })
                SwitchRow(Icons.Rounded.WrapText, "Word wrap", "Wrap long lines instead of scrolling sideways (files over 60,000 characters always scroll)", s.wordWrap, { vm.set(Keys.wordWrap, it) })
                SwitchRow(Icons.Rounded.FormatIndentIncrease, "Auto-indent", "Keep the previous line's indentation when you press Enter", s.autoIndent, { vm.set(Keys.autoIndent, it) })
                SwitchRow(Icons.Rounded.DataObject, "Auto-close brackets and quotes", "Typing ( [ { ' \" or ` also types the closing one", s.autoClose, { vm.set(Keys.autoClose, it) })
                SwitchRow(Icons.Rounded.Save, "Auto-save", "Saves a moment after you stop typing", s.autoSave, { vm.set(Keys.autoSave, it) })
                SwitchRow(Icons.Rounded.HighlightAlt, "Highlight current line", "Tints the line the cursor is on", s.highlightLine, { vm.set(Keys.highlightLine, it) })
                SwitchRow(Icons.Rounded.Keyboard, "Symbol bar", "Row of brackets and symbols above the keyboard", s.symbolBar, { vm.set(Keys.symbolBar, it) })
                SettingsRow(Icons.Rounded.Code, "Languages", "What each language supports: highlighting, autocomplete, running", onClick = { page = "languages" })
            }
            SectionLabel("Files")
            SettingsCard(Modifier.padding(horizontal = 16.dp)) {
                SwitchRow(Icons.Rounded.VisibilityOff, "Show hidden files", "Also list .git and .gradle in the file tree", s.showHiddenFiles, { vm.set(Keys.showHiddenFiles, it) })
            }
            SectionLabel("Discord")
            SettingsCard(Modifier.padding(horizontal = 16.dp)) {
                SettingsRow(Icons.Rounded.Forum, "Rich Presence", statusLine(status, s), onClick = { page = "rpc" })
            }
            SectionLabel("About")
            SettingsCard(Modifier.padding(horizontal = 16.dp)) {
                SettingsRow(Icons.Rounded.Info, "About", "Version ${BuildConfig.VERSION_NAME}", onClick = { page = "about" })
                SettingsRow(Icons.Rounded.School, "App tour", "Replay Bloom's quick guide to BloomCode", onClick = { TourState.replay() })
                SettingsRow(
                    Icons.Rounded.SystemUpdate, "Check for updates",
                    when { vm.checkingUpdate -> "Checking..."; vm.update != null -> "Version ${vm.update?.version} is available"; else -> "You have ${BuildConfig.VERSION_NAME}" },
                    onClick = { vm.checkForUpdates(manual = true) },
                )
                DiscordRow()
            }
        }
    }
}

/** Shows the chosen editor font, size and syntax colours right in Settings, so every change is visible at once. */
@Composable
private fun EditorPreview(s: AppSettings) {
    val dark = LocalIsDark.current
    val family = remember(s.editorFont, s.customFontPath) { com.bloomcode.ide.ui.theme.editorFontFamily(s) }
    fun c(k: com.bloomcode.ide.editor.Tok) = com.bloomcode.ide.ui.theme.syntaxColor(k, dark)
    val text = androidx.compose.ui.text.buildAnnotatedString {
        withStyle(androidx.compose.ui.text.SpanStyle(color = c(com.bloomcode.ide.editor.Tok.Keyword))) { append("const ") }
        append("greeting = ")
        withStyle(androidx.compose.ui.text.SpanStyle(color = c(com.bloomcode.ide.editor.Tok.String))) { append("'Hello, BloomCode'") }
        append(";\n")
        withStyle(androidx.compose.ui.text.SpanStyle(color = c(com.bloomcode.ide.editor.Tok.Comment))) { append("// ${s.indentUnit.replace("\t", "tab")}indent preview") }
    }
    Text(
        text, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(BloomShape.card).background(Bloom.colors.editorBg).padding(14.dp),
        fontFamily = family, fontSize = s.fontSize.sp, lineHeight = (s.fontSize * 1.5f).sp, color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun BackHandlerCompat(onBack: () -> Unit) = androidx.activity.compose.BackHandler(onBack = onBack)

@Composable
private fun StepperRow(icon: ImageVector, title: String, value: Int, range: IntRange, subtitle: String? = null, onChange: (Int) -> Unit) {
    SettingsRow(icon, title, subtitle, trailing = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BloomIconButton(Icons.Rounded.Remove, "Decrease $title", { onChange((value - 1).coerceIn(range)) }, enabled = value > range.first)
            Text("$value", Modifier.widthIn(min = 36.dp), style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            BloomIconButton(Icons.Rounded.Add, "Increase $title", { onChange((value + 1).coerceIn(range)) }, enabled = value < range.last)
        }
    })
}

private fun statusLine(st: RpcStatus, s: AppSettings) = when {
    !s.rpc.enabled -> "Off"
    else -> when (st) {
        RpcStatus.Disabled -> "Off"
        RpcStatus.NotConfigured -> "No Discord application ID in this build"
        RpcStatus.DiscordMissing -> "Discord app not installed"
        RpcStatus.Waiting -> "Waiting for activity"
        RpcStatus.Showing -> "Showing on your profile"
        RpcStatus.Retrying -> "Reconnecting…"
    }
}

@Composable
private fun RpcPage(vm: IdeViewModel, s: AppSettings, status: RpcStatus, shown: RpcActivity?) {
    val on = s.rpc.enabled
    val open = on && !s.rpc.privateMode
    SettingsCard {
        SwitchRow(Icons.Rounded.Forum, "Show on Discord", statusLine(status, s), on, { vm.set(Keys.rpcEnabled, it) })
    }
    if (RpcManager.sdkFailed) Text("The Discord SDK could not load on this phone. Everything else works.", color = Bloom.colors.warning, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp))
    if (on && shown != null) {
        SectionLabel("Preview")
        PresenceCard(shown)
    }
    SectionLabel("Show")
    SettingsCard {
        SwitchRow(Icons.Rounded.Shield, "Private mode", "Only shows that you are using BloomCode", s.rpc.privateMode, { vm.set(Keys.rpcPrivate, it) }, enabled = on)
        SwitchRow(Icons.Rounded.Folder, "Project name", null, s.rpc.showProject, { vm.set(Keys.rpcProject, it) }, enabled = open)
        SwitchRow(Icons.Rounded.Description, "File name", null, s.rpc.showFile, { vm.set(Keys.rpcFile, it) }, enabled = open)
        SwitchRow(Icons.Rounded.Code, "Language", null, s.rpc.showLanguage, { vm.set(Keys.rpcLanguage, it) }, enabled = open)
        SwitchRow(Icons.Rounded.Timer, "Time spent", null, s.rpc.showElapsed, { vm.set(Keys.rpcElapsed, it) }, enabled = open)
    }
    SectionLabel("Activities")
    SettingsCard {
        SwitchRow(Icons.Rounded.Edit, "Editing", null, s.rpc.shareEditing, { vm.set(Keys.rpcEditing, it) }, enabled = open)
        SwitchRow(Icons.Rounded.Terminal, "Terminal", null, s.rpc.shareTerminal, { vm.set(Keys.rpcTerminal, it) }, enabled = open)
        SwitchRow(Icons.Rounded.AccountTree, "Git & GitHub", "The Git tab and the GitHub Hub pages (repo names are never shown for private repos)", s.rpc.shareGit, { vm.set(Keys.rpcGit, it) }, enabled = open)
        SwitchRow(Icons.Rounded.Build, "Builds", null, s.rpc.shareBuild, { vm.set(Keys.rpcBuild, it) }, enabled = open)
        SwitchRow(Icons.Rounded.AccountCircle, "Profile page", "Shows profile activity and your GitHub avatar while you are on the Profile page", s.rpc.shareProfile, { vm.set(Keys.rpcProfile, it) }, enabled = open)
        SwitchRow(Icons.Rounded.Bedtime, "Stay Idle in other apps", "Keeps \"Idle\" on Discord while BloomCode is in the background (shows a small notification). Battery savers may still stop it.", s.rpc.keepIdleInBackground, { vm.set(Keys.rpcKeepIdle, it) })
    }
    Text("Command text, tokens and .env values are never shown.", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
}

/** What your Discord profile shows right now. */
@Composable
private fun PresenceCard(a: RpcActivity) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(BloomShape.cardLarge).background(Bloom.colors.field).hairline(BloomShape.cardLarge).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BloomLogo(56.dp)
        Column(Modifier.weight(1f)) {
            Text("BloomCode", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            Text(a.details, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (a.state != null) Text(a.state, style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (a.smallText != null) Text(a.smallText, style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted, maxLines = 1)
        }
    }
}

@Composable
private fun LanguagesPage() {
    SettingsCard {
        Language.entries.filter { it != Language.PLAIN }.forEach { l ->
            SettingsRow(Icons.Rounded.Code, l.label, l.capabilityLine(), leading = { LangBadge(l) })
        }
    }
    Text("Node runs in the built-in Linux terminal. TypeScript: compile with tsc, then run the JavaScript.", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
}

private const val DEVELOPER = "guyincrown"
private const val DISCORD_INVITE = "https://discord.gg/a5MYaZCCdk"

@Composable
private fun DiscordRow() {
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    SettingsRow(Icons.Rounded.Forum, "Discord server", null, leading = { com.bloomcode.ide.ui.components.BrandLogo("discord") }, onClick = { runCatching { links.openUri(DISCORD_INVITE) } })
}

@Composable
private fun AboutPage() {
    val ctx = LocalContext.current
    fun open(url: String) {
        runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        BloomLogo(64.dp)
        Column { Text("BloomCode", style = MaterialTheme.typography.headlineSmall); Text("Version ${BuildConfig.VERSION_NAME}", color = Bloom.colors.muted, style = MaterialTheme.typography.labelMedium) }
    }
    SettingsCard {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(com.bloomcode.ide.R.drawable.developer), "Developer",
                Modifier.size(64.dp).clip(androidx.compose.foundation.shape.CircleShape),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(DEVELOPER, style = MaterialTheme.typography.titleMedium)
                Text("Div · also isdivreal", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            }
        }
        DiscordRow()
    }
    SettingsCard {
        Text(
            "Hey, I'm Div. Indie dev making Android apps and developer tools, mostly BloomCode right now. Also building Folio and Aero Client.",
            Modifier.padding(horizontal = 18.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted,
        )
        SettingsRow(Icons.Rounded.Person, "Developer portfolio", "crownwtf.vercel.app", onClick = { open(com.bloomcode.ide.forge.Links.PORTFOLIO) })
        SettingsRow(Icons.Rounded.Code, "GitHub", "github.com/guyincrown", onClick = { open("https://github.com/guyincrown") })
        SettingsRow(Icons.Rounded.Public, "BloomCode website", "bloomcodeapp.vercel.app", onClick = { open("https://bloomcodeapp.vercel.app/") })
        SettingsRow(Icons.Rounded.SmartToy, "BotForge website", "botforge.vercel.app", onClick = { open(com.bloomcode.ide.forge.Links.WEBSITE) })
    }
    SettingsCard {
        SettingsRow(Icons.Rounded.Code, "Source", "github.com/guyincrown/BloomCode")
        SettingsRow(Icons.Rounded.Description, "Licenses", "Inter, JGit, AndroidX, Compose, Discord Social SDK")
    }
}
