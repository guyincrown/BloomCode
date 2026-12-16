package com.bloomcode.ide.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.ConfirmDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One message box of the Termux flow: what is missing or what failed, and the one thing that fixes it. */
internal class TermuxPrompt(val title: String, val text: String, val confirm: String, val action: () -> Unit = {})

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Runs commands in Termux and walks the person through what is missing, once, in order: Termux installed, the
 * "Run commands in Termux environment" permission, file access. After each step the original command continues by
 * itself, so nobody has to tap the action a second time. Every failure ends in a message; nothing fails silently.
 */
@Stable
internal class TermuxRunner(private val vm: IdeViewModel, private val ctx: Context, private val scope: CoroutineScope) {
    var prompt by mutableStateOf<TermuxPrompt?>(null)
    var working by mutableStateOf(false); private set
    /** When on, the Termux session holds a wake lock while the command runs, so a bot is not suspended with the screen off. */
    var keepAwake by mutableStateOf(ctx.getSharedPreferences("bloomcode_termux", Context.MODE_PRIVATE).getBoolean("keep_awake", false)); private set

    internal var requestRun: () -> Unit = {}
    internal var requestWrite: () -> Unit = {}

    private val prefs = ctx.getSharedPreferences("bloomcode_termux", Context.MODE_PRIVATE)
    private var pending: String? = null
    private var requesting = false
    private var waitingForSettings = false
    private var awaitingReturn = false

    // ---- entry points -------------------------------------------------------------------------------------------

    fun run(command: String) {
        val cmd = command.trim()
        if (cmd.isEmpty()) return vm.toast("Type a command first")
        if (vm.current == null) return vm.toast("Open a project first")
        if (working) return vm.toast("Still sending the previous command to Termux")
        pending = cmd
        prompt = null
        proceed()
    }

    fun openTermux() {
        val i = try { ctx.packageManager.getLaunchIntentForPackage(TERMUX) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
        if (i == null) vm.toast("Termux is not installed") else start(i)
    }

    fun updateKeepAwake(on: Boolean) { keepAwake = on; prefs.edit().putBoolean("keep_awake", on).apply() }

    /** One screen with everything the Termux link needs, and what to do about each missing piece. */
    fun showStatus() {
        val installed = termuxInstalled(ctx); val perm = hasRunPermission(ctx); val storage = hasStorage(ctx)
        fun mark(ok: Boolean) = if (ok) "OK" else "MISSING"
        val ready = installed && perm && storage
        prompt = TermuxPrompt(
            "Termux status",
            "Termux installed: ${mark(installed)}\nRun-commands permission: ${mark(perm)}\nFile access: ${mark(storage)}\n" +
                "Keep awake (wake lock): ${if (keepAwake) "on" else "off"}\n\n" +
                if (ready) "Everything BloomCode can check is ready. Also run the setup command once in Termux (it sets allow-external-apps, which BloomCode cannot read)."
                else "Tap the button to fix the next missing step; BloomCode continues by itself afterwards.",
            if (ready) "Open Termux shell" else "Fix next step",
        ) { run("true") }
    }

    fun getTermux() = start(Intent(Intent.ACTION_VIEW, Uri.parse(TERMUX_DOWNLOAD_URL)))

    fun copySetup() {
        try {
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Termux setup", TERMUX_SETUP))
            vm.toast("Setup command copied. Paste it in Termux and press Enter.")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { vm.toast("Could not copy: ${e.message ?: "clipboard unavailable"}") }
    }

    fun dismissPrompt() { prompt = null; pending = null; waitingForSettings = false }

    // ---- the step machine ---------------------------------------------------------------------------------------

    private fun proceed() {
        val cmd = pending ?: return
        when (termuxState(ctx)) {
            TermuxState.NotInstalled -> {
                pending = null
                prompt = TermuxPrompt(
                    "Termux is not installed",
                    "Node.js, npm and Python run inside Termux. Install Termux from F-Droid or GitHub (the Google Play version is outdated and does not accept commands from other apps), then run the setup command once.",
                    "Get Termux",
                ) { getTermux() }
            }
            TermuxState.NoRunPermission -> askRunPermission()
            TermuxState.NoStorage -> askStorage()
            TermuxState.Ready -> { pending = null; waitingForSettings = false; startInTermux(cmd) }
        }
    }

    private fun askRunPermission() {
        val activity = ctx.findActivity()
        val asked = prefs.getBoolean("asked_run", false)
        val blocked = asked && activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, TERMUX_RUN_PERMISSION)
        if (blocked) {
            prompt = TermuxPrompt(
                "Allow BloomCode to run commands in Termux",
                "Android will not show this permission dialog again. Open App info > Permissions > Additional permissions and allow \"Run commands in Termux environment\". BloomCode continues with your command when you come back.",
                "Open App info",
            ) { waitingForSettings = true; start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }
        } else {
            prefs.edit().putBoolean("asked_run", true).apply()
            requesting = true
            requestRun()
        }
    }

    private fun askStorage() {
        if (Build.VERSION.SDK_INT >= 30) {
            prompt = TermuxPrompt(
                "Allow file access",
                "BloomCode copies your project to Internal storage/BloomCode/<project> so Termux can read it. .env files, keys and other secrets are never copied. Android calls this \"All files access\". BloomCode continues with your command when you come back.",
                "Open settings",
            ) {
                waitingForSettings = true
                val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                if (!start(i)) start(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            requesting = true
            requestWrite()
        }
    }

    internal fun onRunPermission(granted: Boolean) {
        requesting = false
        if (granted) { proceed(); return }
        val cmd = pending ?: return
        // Some phones (Xiaomi/MIUI and others) deny this permission without showing a dialog. Keep the command usable anyway.
        try { (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Command", cmd)) } catch (_: Exception) {}
        prompt = TermuxPrompt(
            "Allow it in App info",
            "Android did not grant \"Run commands in Termux environment\". Tap Open App info, then Permissions (on Xiaomi: Other permissions) and allow \"Run commands in Termux environment\". BloomCode continues with your command when you come back. Your command was also copied, so you can paste it in Termux yourself.",
            "Open App info",
        ) { waitingForSettings = true; start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }
    }

    internal fun onWritePermission(granted: Boolean) {
        requesting = false
        if (granted) { proceed(); return }
        if (pending == null) return
        prompt = TermuxPrompt("Storage permission needed", "BloomCode cannot copy the project for Termux without it. Nothing was run.", "Try again") { askStorage() }
    }

    /** Called whenever BloomCode comes back to the foreground (from Settings, from Termux, from a permission dialog). */
    internal fun onResume() {
        if (waitingForSettings && pending != null && prompt == null && !requesting) {
            waitingForSettings = false
            if (termuxState(ctx) == TermuxState.Ready) proceed()
            else { pending = null; vm.toast("The permission is still off, so nothing was run. Run the command again after allowing it.") }
        }
        if (awaitingReturn) syncBack(silent = true)
    }

    // ---- running and syncing ------------------------------------------------------------------------------------

    private fun startInTermux(command: String) {
        val p = vm.current ?: return
        working = true
        scope.launch {
            try {
                vm.saveAllBlocking()
                val dir = vm.c.projects.dir(p)
                // Anything an earlier Termux run sent back is merged first, so rebuilding the copy cannot lose it.
                val earlier = withContext(Dispatchers.IO) { importFromTermux(dir, p.id, prefs.getLong("exported_${p.id}", 0L)) }
                if (earlier.changed.isNotEmpty()) vm.reloadFromDisk(earlier.changed)
                val ex = withContext(Dispatchers.IO) { exportForTermux(dir, p.id) }
                prefs.edit().putLong("exported_${p.id}", System.currentTimeMillis()).apply()
                sendToTermux(ctx, buildTermuxScript(command, p.id, ex.dir, returnDir(p.id), keepAwake))
                com.bloomcode.ide.rpc.RpcManager.post(com.bloomcode.ide.rpc.IdeEvent.TermuxRun)
                awaitingReturn = true
                vm.toast(
                    "Running in Termux (${ex.files} files)" +
                        if (ex.withheld.isNotEmpty()) ". ${ex.withheld.size} secret file${if (ex.withheld.size == 1) "" else "s"} (such as .env) not copied." else "",
                )
            } catch (e: TermuxException) {
                prompt = TermuxPrompt("Could not run in Termux", e.message ?: "Unknown error.", "Copy setup command") { copySetup() }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                prompt = TermuxPrompt("Could not run in Termux", e.message ?: e.javaClass.simpleName, "OK")
            } finally { working = false }
        }
    }

    /** Brings the files Termux changed (package.json after npm install, generated files...) back into the project. */
    fun syncBack(silent: Boolean = false) {
        val p = vm.current
        if (p == null) { if (!silent) vm.toast("Open a project first"); return }
        if (!hasStorage(ctx)) { if (!silent) vm.toast("BloomCode needs file access to read what Termux changed."); return }
        scope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { importFromTermux(vm.c.projects.dir(p), p.id, prefs.getLong("exported_${p.id}", 0L)) } }
            res.onFailure { if (!silent) vm.toast("Sync failed: ${it.message ?: it.javaClass.simpleName}") }
            res.onSuccess { r ->
                if (r.changed.isNotEmpty()) { awaitingReturn = false; vm.reloadFromDisk(r.changed) }
                val msg = buildString {
                    if (r.changed.isNotEmpty()) append("Brought back ${r.changed.size} file${if (r.changed.size == 1) "" else "s"} from Termux")
                    if (r.conflicts.isNotEmpty()) {
                        if (isNotEmpty()) append(". ")
                        append("Kept your BloomCode version of ${r.conflicts.take(3).joinToString()}${if (r.conflicts.size > 3) " and ${r.conflicts.size - 3} more" else ""} (edited in both places)")
                    }
                }
                if (msg.isNotEmpty()) vm.toast(msg) else if (!silent) vm.toast("Nothing to bring back. Files only come back after the command in Termux finishes.")
            }
        }
    }

    private fun start(intent: Intent): Boolean = try { ctx.startActivity(intent); true } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { vm.toast("Could not open that screen"); false }
}

@Composable
internal fun rememberTermuxRunner(vm: IdeViewModel): TermuxRunner {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val runner = remember(vm, ctx) { TermuxRunner(vm, ctx, scope) }
    val askRun = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { runner.onRunPermission(it) }
    val askWrite = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { runner.onWritePermission(it) }
    SideEffect {
        runner.requestRun = { askRun.launch(TERMUX_RUN_PERMISSION) }
        runner.requestWrite = { askWrite.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, runner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) runner.onResume() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    runner.prompt?.let { p ->
        ConfirmDialog(p.title, p.text, p.confirm, { runner.prompt = null; p.action() }, { runner.dismissPrompt() })
    }
    return runner
}
