package com.bloomcode.ide.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*

/**
 * Termux page. All Termux logic (constants, permissions, export, the command itself) lives in TermuxBridge.kt and
 * TermuxRunner.kt; this screen only draws the actions, so nothing is declared twice.
 */
@Composable
fun TermuxScreen(vm: IdeViewModel, bottomInset: Dp, pending: String?, onPendingHandled: () -> Unit) {
    val project = vm.current
    val runner = rememberTermuxRunner(vm)
    var custom by remember { mutableStateOf("") }

    LaunchedEffect(pending) { if (pending != null) { custom = pending; runner.run(pending); onPendingHandled() } }

    Column(Modifier.fillMaxSize()) {
        BloomTopBar("Termux", subtitle = project?.name ?: "No project open")
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = bottomInset + 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionLabel("One-time setup")
            SettingsCard {
                SettingsRow(Icons.Rounded.Download, "Get Termux", "Install the F-Droid or GitHub version, not the Google Play one", onClick = { runner.getTermux() })
                SettingsRow(Icons.Rounded.ContentCopy, "Copy setup command", "Paste it in Termux once. It allows commands from BloomCode and installs Node.js, Python, Git and nano", onClick = { runner.copySetup() })
                SettingsRow(Icons.Rounded.Terminal, "Open Termux", "Switch to the Termux app", onClick = { runner.openTermux() })
            }
            if (project != null) {
                SectionLabel("What do you want to do?")
                SettingsCard {
                    SettingsRow(Icons.Rounded.Download, "Install packages", "Runs npm install in this project's folder in Termux", onClick = { runner.run("npm install") })
                    SettingsRow(Icons.Rounded.Folder, "Open shell here", "A Termux session opened in a copy of this project (~/bloomcode/${project.id})", onClick = { runner.run("true") })
                    SettingsRow(Icons.Rounded.Sync, "Bring back changes", "Copies files the last command changed (package.json, generated files) back into the project. .env and keys never travel", onClick = { runner.syncBack() })
                }
                SectionLabel("Custom command")
                BloomTextField(custom, { custom = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = "npm install discord.js", monospace = true)
                BloomButton("Run in Termux", { runner.run(custom) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), Icons.Rounded.Send, enabled = custom.isNotBlank())
            }
        }
    }
}
