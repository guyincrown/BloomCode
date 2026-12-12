package com.bloomcode.ide.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TERMUX = "com.termux"
private const val RUN_PERMISSION = "com.termux.permission.RUN_COMMAND"
private const val SETUP = "mkdir -p ~/.termux && echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings && termux-setup-storage && pkg install -y nodejs python nano"
private fun hasStorage(ctx: Context) =
    if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

/** Copies the project where Termux can read it. .env files are left out so secrets stay off shared storage. */
private fun export(src: File, id: String): File {
    val dst = File(Environment.getExternalStorageDirectory(), "BloomCode/$id")
    dst.deleteRecursively()
    check(dst.mkdirs()) { "Could not write to ${dst.path}" }
    src.walkTopDown().onEnter { it.name != "node_modules" && it.name != ".git" }
        .filter { it.isFile && !(it.name == ".env" || it.name == ".env.local") }
        .forEach { it.copyTo(File(dst, it.relativeTo(src).path), overwrite = true) }
    return dst
}

private fun send(ctx: Context, script: String) {
    val intent = Intent("com.termux.RUN_COMMAND")
        .setClassName(TERMUX, "com.termux.app.RunCommandService")
        .putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
        .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", script))
        .putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
        .putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
    ctx.startForegroundService(intent)
    ctx.packageManager.getLaunchIntentForPackage(TERMUX)?.let { ctx.startActivity(it) }
}

@Composable
fun TermuxScreen(vm: IdeViewModel, bottomInset: Dp, pending: String?, onPendingHandled: () -> Unit) {
    val project = vm.current
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var custom by remember { mutableStateOf("") }
    val askRun = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        vm.toast(if (ok) "Allowed. Tap the action again." else "Allow it in App info > Permissions > Additional permissions")
    }
    val askWrite = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun openLink(intent: Intent) {
        try { ctx.startActivity(intent) } catch (e: Exception) { vm.toast("Could not open that screen") }
    }

    fun run(command: String) {
        val p = project ?: return vm.toast("Open a project first")
        if (ctx.packageManager.getLaunchIntentForPackage(TERMUX) == null) return vm.toast("Install Termux first")
        if (ctx.checkSelfPermission(RUN_PERMISSION) != PackageManager.PERMISSION_GRANTED) return askRun.launch(RUN_PERMISSION)
        if (!hasStorage(ctx)) {
            if (Build.VERSION.SDK_INT >= 30) openLink(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            else askWrite.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        scope.launch {
            try {
                vm.saveAllBlocking()
                val dir = withContext(Dispatchers.IO) { export(vm.c.projects.dir(p), p.id) }
                val work = "\"\$HOME/bloomcode/${p.id}\""
                send(ctx, "mkdir -p $work && cp -rf \"${dir.path}/.\" $work/ && cd $work && { $command\n}; echo; exec bash")
            } catch (e: Exception) { vm.toast(e.message ?: "Could not start Termux") }
        }
    }

    LaunchedEffect(pending) { if (pending != null) { custom = pending; run(pending); onPendingHandled() } }

    Column(Modifier.fillMaxSize()) {
        BloomTopBar("Termux", subtitle = project?.name ?: "No project open")
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = bottomInset + 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionLabel("One-time setup")
            SettingsCard {
                SettingsRow(Icons.Rounded.Download, "Get Termux", "Install the F-Droid version",
                    onClick = { openLink(Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/"))) })
                SettingsRow(Icons.Rounded.ContentCopy, "Copy setup command", "Paste it in Termux once",
                    onClick = { clipboard.setText(AnnotatedString(SETUP)); vm.toast("Setup command copied") })
                SettingsRow(Icons.Rounded.Terminal, "Open Termux", null,
                    onClick = { ctx.packageManager.getLaunchIntentForPackage(TERMUX)?.let { openLink(it) } ?: vm.toast("Termux is not installed") })
            }
            if (project != null) {
                SectionLabel("What do you want to do?")
                SettingsCard {
                    SettingsRow(Icons.Rounded.Download, "Install packages", "npm install", onClick = { run("npm install") })
                    SettingsRow(Icons.Rounded.Folder, "Open shell here", "Termux in this project's folder", onClick = { run("true") })
                }
                SectionLabel("Custom command")
                BloomTextField(custom, { custom = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = "npm install discord.js", monospace = true)
                BloomButton("Run in Termux", { run(custom) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), Icons.Rounded.Send, enabled = custom.isNotBlank())
            }
        }
    }
}
