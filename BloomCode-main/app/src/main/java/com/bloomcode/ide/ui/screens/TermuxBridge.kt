package com.bloomcode.ide.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import java.io.File
import java.nio.file.Files

/*
 * The one place that knows how BloomCode talks to Termux. TerminalScreen and TermuxScreen both use it (through
 * TermuxRunner), so there is exactly one copy of every constant and helper in this package.
 */

/** Optional hand-off to the Termux app, for runtimes Android does not have (node, npm, python). */
internal const val TERMUX = "com.termux"
internal const val TERMUX_RUN_PERMISSION = "com.termux.permission.RUN_COMMAND"
internal const val TERMUX_RUN_SERVICE = "com.termux.app.RunCommandService"
internal const val TERMUX_RUN_ACTION = "com.termux.RUN_COMMAND"
internal const val TERMUX_BASH = "/data/data/com.termux/files/usr/bin/bash"
internal const val TERMUX_DOWNLOAD_URL = "https://f-droid.org/packages/com.termux/"

/**
 * Paste this in Termux once. It is safe to run again: it never adds the setting twice. It allows other apps to send
 * commands (allow-external-apps), reloads Termux's settings, asks for storage access and installs Node.js, Python,
 * Git and nano.
 */
internal const val TERMUX_SETUP =
    "mkdir -p ~/.termux && touch ~/.termux/termux.properties && " +
        "{ if grep -q '^allow-external-apps' ~/.termux/termux.properties; then " +
        "sed -i 's/^allow-external-apps.*/allow-external-apps = true/' ~/.termux/termux.properties; " +
        "else echo 'allow-external-apps = true' >> ~/.termux/termux.properties; fi; } && " +
        "termux-reload-settings && termux-setup-storage && pkg update -y && pkg install -y nodejs python git nano"

/** Why a command cannot be sent yet. [Ready] means nothing is missing. */
internal enum class TermuxState { NotInstalled, NoRunPermission, NoStorage, Ready }

internal class TermuxException(message: String) : Exception(message)

internal fun termuxInstalled(ctx: Context): Boolean =
    try { ctx.packageManager.getLaunchIntentForPackage(TERMUX) != null } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { false }

internal fun hasRunPermission(ctx: Context): Boolean =
    ctx.checkSelfPermission(TERMUX_RUN_PERMISSION) == PackageManager.PERMISSION_GRANTED

internal fun hasStorage(ctx: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

internal fun termuxState(ctx: Context): TermuxState = when {
    !termuxInstalled(ctx) -> TermuxState.NotInstalled
    !hasRunPermission(ctx) -> TermuxState.NoRunPermission
    !hasStorage(ctx) -> TermuxState.NoStorage
    else -> TermuxState.Ready
}

// ---- what may leave the app --------------------------------------------------------------------------------------------

private val ENV_TEMPLATES = setOf(".env.example", ".env.sample", ".env.template", ".env.dist", ".env.defaults")
private val SECRET_SUFFIXES = listOf(".pem", ".key", ".p12", ".pfx", ".p8", ".jks", ".keystore", ".env")
private val SECRET_NAMES = setOf(
    ".npmrc", ".netrc", ".pypirc", ".git-credentials", ".htpasswd", "id_rsa", "id_dsa", "id_ecdsa", "id_ed25519",
    "credentials.json", "secrets.json", "secrets.yml", "secrets.yaml", "secret.json", "client_secret.json",
)

/**
 * True for files that must never be copied to shared storage or sent to Termux: every .env variant (except the
 * documented example/template files, which hold no values), private keys, keystores and credential files.
 */
internal fun isSensitiveForExport(name: String): Boolean {
    val n = name.lowercase()
    if (n.startsWith(".env")) return n !in ENV_TEMPLATES
    if (n in SECRET_NAMES) return true
    if (n.startsWith("service-account") && n.endsWith(".json")) return true
    return SECRET_SUFFIXES.any { n.endsWith(it) }
}

private val SKIPPED_DIRS = setOf("node_modules", ".git")

private fun isLink(f: File): Boolean = try { Files.isSymbolicLink(f.toPath()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { true }

// ---- export (BloomCode -> shared storage -> Termux) ----------------------------------------------------------------------

internal class ExportResult(val dir: File, val files: Int, val dirs: Int, val withheld: List<String>)

internal fun exportDir(id: String): File = File(Environment.getExternalStorageDirectory(), "BloomCode/$id")

/** Changed files that Termux sends back land here (and only here); BloomCode imports them with [importFromTermux]. */
internal fun returnDir(id: String): File = File(Environment.getExternalStorageDirectory(), "BloomCode/.return/$id")

/**
 * Copies the project where Termux can read it, keeping the folder structure (empty folders included) and file dates.
 * node_modules and .git are left out, and so is every sensitive file ([isSensitiveForExport]): those names are
 * reported in [ExportResult.withheld] so the UI can say so. Anything an older export left behind is removed first,
 * which also guarantees no secret survives in shared storage.
 */
internal fun exportForTermux(src: File, id: String): ExportResult {
    val dst = exportDir(id)
    if (dst.exists() && !dst.deleteRecursively()) throw TermuxException("Could not clear the old copy in ${dst.path}. Check BloomCode's file access.")
    if (!dst.mkdirs() && !dst.isDirectory) throw TermuxException("Could not write to ${dst.path}. Allow \"All files access\" for BloomCode.")
    var files = 0; var dirs = 0
    val withheld = ArrayList<String>()
    val srcRoot = src.canonicalFile
    srcRoot.walkTopDown().onEnter { it == srcRoot || (it.name !in SKIPPED_DIRS && !isLink(it)) }.forEach { f ->
        if (f == srcRoot || isLink(f)) return@forEach
        val rel = f.relativeTo(srcRoot).path
        when {
            f.isDirectory -> { File(dst, rel).mkdirs(); dirs += 1 }
            !f.isFile -> {}
            isSensitiveForExport(f.name) -> { withheld.add(rel) }
            else -> {
                val out = File(dst, rel)
                out.parentFile?.mkdirs()
                f.copyTo(out, overwrite = true)
                out.setLastModified(f.lastModified())
                files += 1
            }
        }
    }
    return ExportResult(dst, files, dirs, withheld)
}

// ---- import (Termux -> shared storage -> BloomCode) ----------------------------------------------------------------------

internal class SyncResult(val changed: List<String>, val conflicts: List<String>, val skipped: Int)

/**
 * Brings the files Termux changed back into the project. Only files in [returnDir] are considered. A file is skipped
 * when it is sensitive, lies outside the project, or was edited in BloomCode after the project was exported (the
 * BloomCode version wins and is listed in [SyncResult.conflicts]). The return folder is emptied afterwards.
 */
internal fun importFromTermux(projectDir: File, id: String, exportedAt: Long): SyncResult {
    val from = returnDir(id)
    if (!from.isDirectory) return SyncResult(emptyList(), emptyList(), 0)
    val root = projectDir.canonicalFile
    val changed = ArrayList<String>(); val conflicts = ArrayList<String>()
    var skipped = 0
    from.walkTopDown().filter { it.isFile }.forEach { f ->
        val rel = f.relativeTo(from).path
        val target = File(root, rel)
        val inside = try { target.canonicalPath.startsWith(root.path + File.separator) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { false }
        if (!inside || isLink(f) || isSensitiveForExport(f.name) || rel.split(File.separatorChar).any { it in SKIPPED_DIRS }) { skipped++; return@forEach }
        if (target.isFile && target.readBytes().contentEquals(f.readBytes())) return@forEach
        if (target.isFile && exportedAt > 0 && target.lastModified() > exportedAt + 2000) { conflicts += rel; return@forEach }
        target.parentFile?.mkdirs()
        f.copyTo(target, overwrite = true)
        changed += rel
    }
    from.deleteRecursively()
    return SyncResult(changed, conflicts, skipped)
}

// ---- the command that runs inside Termux --------------------------------------------------------------------------------

/** Single-quotes [s] for bash so spaces, quotes and $ in paths can never change the command. */
internal fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

/**
 * Builds the bash script Termux runs. [command] is placed verbatim inside a { } group, so pipes, &&, quotes,
 * redirects and multi-line scripts keep their meaning. The script:
 *  1. copies the exported project into ~/bloomcode/<id> (existing node_modules and .env there are kept),
 *  2. cd's there and runs the command, showing its output in the Termux session,
 *  3. prints the exit code, sends files the command changed back to BloomCode, and leaves a shell open in the folder.
 */
internal fun buildTermuxScript(command: String, id: String, exported: File, back: File, keepAwake: Boolean = false): String {
    val skipNames = listOf(".env*", "*.pem", "*.key", "*.p12", "*.pfx", "*.p8", "*.jks", "*.keystore", "*.env", ".npmrc", ".netrc", ".pypirc",
        ".git-credentials", "id_rsa", "id_dsa", "id_ecdsa", "id_ed25519", "credentials.json", "secrets.json", "secrets.yml", "secrets.yaml", "client_secret.json", "service-account*.json")
    val notNames = skipNames.joinToString(" ") { "! -name ${shellQuote(it)}" }
    return buildString {
        append("WORK=\"\$HOME/bloomcode/").append(id.replace(Regex("[^A-Za-z0-9._-]"), "_")).append("\"\n")
        append("SRC=").append(shellQuote(exported.path)).append("\n")
        append("BACK=").append(shellQuote(back.path)).append("\n")
        append("mkdir -p \"\$WORK\" || { echo 'BloomCode: cannot create '\"\$WORK\"; exec bash; }\n")
        append("if [ -d \"\$SRC\" ]; then cp -rf \"\$SRC\"/. \"\$WORK\"/ || echo 'BloomCode: some files could not be copied.'\n")
        append("else echo 'BloomCode: cannot read '\"\$SRC\"'. Run termux-setup-storage in Termux and allow storage, then run again.'; fi\n")
        append("cd \"\$WORK\" || { echo 'BloomCode: cannot open '\"\$WORK\"; exec bash; }\n")
        append("MARK=\"\$(mktemp)\"\n")
        append("trap : INT\n")
        if (keepAwake) append("command -v termux-wake-lock >/dev/null 2>&1 && termux-wake-lock && echo '[BloomCode] Termux wake lock on (keeps the command running with the screen off)'\n")
        append("{ ").append(command).append("\n}\n")
        append("RC=\$?\n")
        append("trap - INT\n")
        if (keepAwake) append("command -v termux-wake-unlock >/dev/null 2>&1 && termux-wake-unlock\n")
        append("echo\n")
        append("echo \"[BloomCode] finished with exit code \$RC in \$PWD\"\n")
        append("if [ -d \"\$(dirname \"\$BACK\")\" ] || mkdir -p \"\$(dirname \"\$BACK\")\" 2>/dev/null; then\n")
        append("  rm -rf \"\$BACK\"; mkdir -p \"\$BACK\" 2>/dev/null && find . -type f -newer \"\$MARK\" ! -path './node_modules/*' ! -path './.git/*' ")
        append(notNames).append(" -exec cp --parents -p {} \"\$BACK\"/ \\; 2>/dev/null\n")
        append("fi\n")
        append("rm -f \"\$MARK\"\n")
        append("exec bash\n")
    }
}

/**
 * Sends [script] to Termux's RunCommandService as a foreground session and brings Termux to the front. Throws a
 * [TermuxException] with a message the user can act on; it never fails silently.
 */
internal fun sendToTermux(ctx: Context, script: String) {
    if (!termuxInstalled(ctx)) throw TermuxException("Termux is not installed. Install it from F-Droid or GitHub (not Google Play).")
    val intent = Intent(TERMUX_RUN_ACTION)
        .setClassName(TERMUX, TERMUX_RUN_SERVICE)
        .putExtra("com.termux.RUN_COMMAND_PATH", TERMUX_BASH)
        .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", script))
        .putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
        .putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
        .putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
        .putExtra("com.termux.RUN_COMMAND_LABEL", "BloomCode")
    val started = try {
        ctx.startForegroundService(intent)
    } catch (e: SecurityException) {
        throw TermuxException("Termux refused the command. Allow \"Run commands in Termux environment\" for BloomCode in App info > Permissions, and run the Termux setup command once.")
    } catch (e: IllegalStateException) {
        throw TermuxException("Android would not let BloomCode start Termux's command service. Open Termux once, then try again.")
    } catch (e: RuntimeException) {
        throw TermuxException("Could not send the command to Termux: ${e.message ?: e.javaClass.simpleName}")
    }
    if (started == null) throw TermuxException("This Termux has no command service. Install the F-Droid or GitHub version of Termux (the Google Play version is outdated).")
    // Termux can only open its own window from the background with "Display over other apps"; opening it from here always works.
    try { ctx.packageManager.getLaunchIntentForPackage(TERMUX)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { ctx.startActivity(it) } } catch (_: Exception) {}
}
