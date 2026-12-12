package com.bloomcode.ide.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.data.AppSettings
import com.bloomcode.ide.data.Keys
import com.bloomcode.ide.editor.Language
import com.bloomcode.ide.rpc.RpcActivity
import com.bloomcode.ide.rpc.RpcManager
import com.bloomcode.ide.rpc.RpcStatus
import com.bloomcode.ide.runtime.NodeNative
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Accents
import com.bloomcode.ide.ui.theme.Bloom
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
            val out = File(dir, "custom.ttf")
            ctx.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
            android.graphics.Typeface.createFromFile(out) // throws if not a font
            vm.set(Keys.customFontPath, out.absolutePath); vm.set(Keys.editorFont, 2); vm.toast("Font imported")
        } catch (e: Exception) { vm.toast("That file is not a usable font") }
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
        BloomTopBar("Settings")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = bottomInset + 16.dp)) {
            SectionLabel("Appearance")
            SettingsCard(Modifier.padding(horizontal = 16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Theme", style = MaterialTheme.typography.labelLarge, color = Bloom.colors.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("System", "Dark", "Light").forEachIndexed { i, l -> BloomChip(l, s.themeMode == i, { vm.set(Keys.themeMode, i) }) }
                    }
                    Text("Accent", style = MaterialTheme.typography.labelLarge, color = Bloom.colors.muted)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val dark = LocalIsDark.current
                        Accents.forEachIndexed { i, a ->
                            val c = if (dark) a.dark else a.light
                            Box(Modifier.size(40.dp).clip(CircleShape).background(c).clickable { vm.set(Keys.accent, i) }, contentAlignment = Alignment.Center) {
                                if (s.accent == i) Icon(Icons.Rounded.Check, a.name, tint = if (dark) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White)
                            }
                        }
                    }
                }
                SwitchRow(Icons.Rounded.Animation, "Animations", "Springs, transitions and reveals", s.animations, { vm.set(Keys.animations, it) })
                SwitchRow(Icons.Rounded.Vibration, "Haptics", null, s.haptics, { vm.set(Keys.haptics, it) })
            }
            SectionLabel("Editor")
            SettingsCard(Modifier.padding(horizontal = 16.dp)) {
                StepperRow(Icons.Rounded.FormatSize, "Font size", s.fontSize, 10..28) { vm.set(Keys.fontSize, it) }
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
                StepperRow(Icons.Rounded.KeyboardTab, "Tab size", s.tabSize, 2..8) { vm.set(Keys.tabSize, it) }
                SwitchRow(Icons.Rounded.SpaceBar, "Indent with spaces", "Off uses tab characters", s.useSpaces, { vm.set(Keys.useSpaces, it) })
                SwitchRow(Icons.Rounded.FormatListNumbered, "Line numbers", null, s.lineNumbers, { vm.set(Keys.lineNumbers, it) })
                SwitchRow(Icons.Rounded.WrapText, "Word wrap", null, s.wordWrap, { vm.set(Keys.wordWrap, it) })
                SwitchRow(Icons.Rounded.FormatIndentIncrease, "Auto-indent", null, s.autoIndent, { vm.set(Keys.autoIndent, it) })
                SwitchRow(Icons.Rounded.DataObject, "Auto-close brackets and quotes", null, s.autoClose, { vm.set(Keys.autoClose, it) })
                SwitchRow(Icons.Rounded.Save, "Auto-save", "Saves a moment after you stop typing", s.autoSave, { vm.set(Keys.autoSave, it) })
                SwitchRow(Icons.Rounded.HighlightAlt, "Highlight current line", null, s.highlightLine, { vm.set(Keys.highlightLine, it) })
                SwitchRow(Icons.Rounded.Keyboard, "Symbol bar", "Quick keys above the keyboard", s.symbolBar, { vm.set(Keys.symbolBar, it) })
                SettingsRow(Icons.Rounded.Code, "Language support", "What each language can really do", onClick = { page = "languages" })
            }
            SectionLabel("Runtime")
            SettingsCard(Modifier.padding(horizontal = 16.dp)) {
                SettingsRow(Icons.Rounded.Memory, "Node.js", if (NodeNative.isBundled()) "Bundled runtime available" else "Not bundled in this build. Node commands will report this.")
                SwitchRow(Icons.Rounded.Notifications, "Foreground service", "Notification that keeps jobs alive in the background", s.foregroundService, { vm.set(Keys.foregroundService, it) })
                SwitchRow(Icons.Rounded.Lock, "Keep CPU awake while running", "Uses a wake lock. Drains battery.", s.wakeLock, { vm.set(Keys.wakeLock, it) }, enabled = s.foregroundService)
                SwitchRow(Icons.Rounded.Warning, "Allow npm install scripts", "Off by default: install scripts often need native tools that Android lacks", s.npmRunScripts, { vm.set(Keys.npmRunScripts, it) })
                StepperRow(Icons.Rounded.TextFields, "Terminal font size", s.terminalFontSize, 9..20) { vm.set(Keys.terminalFontSize, it) }
                SwitchRow(Icons.Rounded.VisibilityOff, "Show hidden files", "In the file explorer", s.showHiddenFiles, { vm.set(Keys.showHiddenFiles, it) })
                var regDialog by remember { mutableStateOf(false) }
                SettingsRow(Icons.Rounded.Dns, "npm registry", s.npmRegistry, onClick = { regDialog = true })
                if (regDialog) InputDialog("npm registry", s.npmRegistry, "Save", { vm.set(Keys.npmRegistry, if (it.endsWith("/")) it else "$it/"); regDialog = false }, { regDialog = false }, placeholder = "https://registry.npmjs.org/", validate = { if (!it.startsWith("https://") && !it.startsWith("http://")) "Enter a URL" else null })
            }
            SectionLabel("Discord")
            SettingsCard(Modifier.padding(horizontal = 16.dp)) {
                SettingsRow(Icons.Rounded.Forum, "Rich Presence", statusLine(status, s), onClick = { page = "rpc" })
            }
            SectionLabel("About")
            SettingsCard(Modifier.padding(horizontal = 16.dp)) {
                SettingsRow(Icons.Rounded.Info, "About BloomCode", "Version 0.1.0", onClick = { page = "about" })
            }
        }
    }
}

@Composable
private fun BackHandlerCompat(onBack: () -> Unit) = androidx.activity.compose.BackHandler(onBack = onBack)

@Composable
private fun StepperRow(icon: ImageVector, title: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    SettingsRow(icon, title, trailing = {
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
        RpcStatus.NotConfigured -> "Not configured in this build (no Discord application ID)"
        RpcStatus.DiscordMissing -> "Discord app not found on this phone"
        RpcStatus.Waiting -> "Waiting for activity"
        RpcStatus.Showing -> "Showing on your profile"
        RpcStatus.Retrying -> "Reconnecting…"
    }
}

@Composable
private fun RpcPage(vm: IdeViewModel, s: AppSettings, status: RpcStatus, shown: RpcActivity?) {
    SettingsCard {
        SwitchRow(Icons.Rounded.Forum, "Show activity on Discord", statusLine(status, s), s.rpc.enabled, { vm.set(Keys.rpcEnabled, it) })
    }
    if (RpcManager.sdkFailed) Text("The Discord SDK could not be loaded on this device. BloomCode works normally without it.", color = Bloom.colors.warning, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp))
    if (shown != null && s.rpc.enabled) {
        SectionLabel("Currently shown")
        SettingsCard { SettingsRow(Icons.Rounded.Visibility, shown.details, shown.state) }
    }
    SectionLabel("Privacy")
    SettingsCard {
        SwitchRow(Icons.Rounded.Shield, "Private mode", "Shows only a generic \"Using BloomCode\"", s.rpc.privateMode, { vm.set(Keys.rpcPrivate, it) }, enabled = s.rpc.enabled)
        SwitchRow(Icons.Rounded.Folder, "Show project name", null, s.rpc.showProject, { vm.set(Keys.rpcProject, it) }, enabled = s.rpc.enabled && !s.rpc.privateMode)
        SwitchRow(Icons.Rounded.Description, "Show file names", null, s.rpc.showFile, { vm.set(Keys.rpcFile, it) }, enabled = s.rpc.enabled && !s.rpc.privateMode)
        SwitchRow(Icons.Rounded.Code, "Show language", "Also controls the small language icon", s.rpc.showLanguage, { vm.set(Keys.rpcLanguage, it) }, enabled = s.rpc.enabled && !s.rpc.privateMode)
        SwitchRow(Icons.Rounded.Timer, "Show elapsed time", null, s.rpc.showElapsed, { vm.set(Keys.rpcElapsed, it) }, enabled = s.rpc.enabled && !s.rpc.privateMode)
    }
    SectionLabel("Share these activities")
    SettingsCard {
        val on = s.rpc.enabled && !s.rpc.privateMode
        SwitchRow(Icons.Rounded.Edit, "Editing", null, s.rpc.shareEditing, { vm.set(Keys.rpcEditing, it) }, enabled = on)
        SwitchRow(Icons.Rounded.Terminal, "Terminal and scripts", null, s.rpc.shareTerminal, { vm.set(Keys.rpcTerminal, it) }, enabled = on)
        SwitchRow(Icons.Rounded.SmartToy, "Discord bot work", null, s.rpc.shareBot, { vm.set(Keys.rpcBot, it) }, enabled = on)
        SwitchRow(Icons.Rounded.AccountTree, "Git", null, s.rpc.shareGit, { vm.set(Keys.rpcGit, it) }, enabled = on)
        SwitchRow(Icons.Rounded.Build, "Builds and tests", null, s.rpc.shareBuild, { vm.set(Keys.rpcBuild, it) }, enabled = on)
    }
    Text("Command text, environment values, tokens and files such as .env or *.pem are never shown, whatever these switches say.", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
}

@Composable
private fun LanguagesPage() {
    Text("Exactly what BloomCode does for each language. \"Runs with Node.js\" means the code is executed; \"Preview only\" means it is rendered, not run; \"No runtime\" means you can edit it but BloomCode cannot run it.", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
    SettingsCard {
        Language.entries.filter { it != Language.PLAIN }.forEach { l -> SettingsRow(Icons.Rounded.Code, l.label, l.capabilityLine()) }
    }
    Text("TypeScript can be compiled by you: install typescript with npm in the Terminal and run npx tsc, then run the resulting JavaScript. Code folding is not implemented.", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
}

@Composable
private fun AboutPage() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        BloomLogo(64.dp)
        Column { Text("BloomCode", style = MaterialTheme.typography.headlineSmall); Text("Version 0.1.0", color = Bloom.colors.muted, style = MaterialTheme.typography.labelMedium) }
    }
    SettingsCard {
        SettingsRow(Icons.Rounded.Code, "Source", "github.com/guyincrown/BloomCode")
        SettingsRow(Icons.Rounded.Description, "Open source components", "Inter (SIL OFL 1.1), JGit (EDL), AndroidX and Jetpack Compose (Apache 2.0), Node.js (MIT), Discord Social SDK")
    }
}
