package com.bloomcode.ide.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import java.io.File

/** Optional hand-off to the Termux app, for runtimes Android does not have (node, npm, python). */
internal const val TERMUX = "com.termux"
internal const val TERMUX_RUN_PERMISSION = "com.termux.permission.RUN_COMMAND"
internal const val TERMUX_SETUP = "mkdir -p ~/.termux && echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings && termux-setup-storage && pkg install -y nodejs python nano"

internal fun hasStorage(ctx: Context) =
    if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

/** Copies the project where Termux can read it. .env files are left out so secrets stay off shared storage. */
internal fun exportForTermux(src: File, id: String): File {
    val dst = File(Environment.getExternalStorageDirectory(), "BloomCode/$id")
    dst.deleteRecursively()
    check(dst.mkdirs()) { "Could not write to ${dst.path}" }
    src.walkTopDown().onEnter { it.name != "node_modules" && it.name != ".git" }
        .filter { it.isFile && !(it.name == ".env" || it.name == ".env.local") }
        .forEach { it.copyTo(File(dst, it.relativeTo(src).path), overwrite = true) }
    return dst
}

internal fun sendToTermux(ctx: Context, script: String) {
    val intent = Intent("com.termux.RUN_COMMAND")
        .setClassName(TERMUX, "com.termux.app.RunCommandService")
        .putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
        .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", script))
        .putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
        .putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
    ctx.startForegroundService(intent)
    ctx.packageManager.getLaunchIntentForPackage(TERMUX)?.let { ctx.startActivity(it) }
}
