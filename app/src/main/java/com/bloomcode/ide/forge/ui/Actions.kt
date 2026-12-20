package com.bloomcode.ide.forge.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import com.bloomcode.ide.forge.data.Bot
import com.bloomcode.ide.forge.workspace.Sync
import com.bloomcode.ide.forge.workspace.Workspace

object Actions {
    fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    fun copy(ctx: Context, label: String, text: String) {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
        toast(ctx, "Copied")
    }

    fun shareZip(ctx: Context, bot: Bot, flat: Boolean = false) {
        Sync.flush()
        val zip = Workspace.exportZip(ctx, bot, flat)
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", zip)
        val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Export ${bot.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
