package com.bloomcode.ide.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.net.URLConnection

/**
 * "Fix with ChatGPT". Writes the open file (including unsaved edits) to a temp file and shares it to the ChatGPT app together
 * with a fix prompt, so it arrives as an attachment. When that is not possible (ChatGPT is missing, the code is too big to attach,
 * or ChatGPT refuses the share) the prompt and the code are copied instead, ready to paste into the message box.
 *
 * Android gives no way to read ChatGPT's own attachment counter, so "full" means one of those cases, or the person picking
 * "Copy code and prompt" themselves.
 */
object ChatGptFix {
    const val PACKAGE = "com.openai.chatgpt"
    private const val MAX_ATTACH_CHARS = 300_000

    /** The message sent along with the file. Edit this text to change what ChatGPT is asked. */
    private const val PROMPT =
        "Fix the code in the attached file. Find every bug, error and bad practice in it and correct them. " +
        "Keep the existing behaviour, style and structure unless a change is needed for the fix. " +
        "Reply with the complete corrected file in one code block, then a short list of what you changed and why."

    enum class Outcome { Attached, Copied }

    fun installed(ctx: Context): Boolean =
        try { ctx.packageManager.getPackageInfo(PACKAGE, 0); true } catch (e: PackageManager.NameNotFoundException) { false }

    /** ChatGPT's own launcher icon, so the real logo is shown without bundling it. Null when the app is not installed. */
    fun icon(ctx: Context): Drawable? =
        try { ctx.packageManager.getApplicationIcon(PACKAGE) } catch (e: PackageManager.NameNotFoundException) { null }

    private fun message(name: String) = "$PROMPT\n\n(File: $name)"

    private fun asText(name: String, code: String) = "$PROMPT\n\nFile: $name\n\n```\n$code\n```"

    fun send(ctx: Context, name: String, code: String): Outcome {
        if (installed(ctx) && code.length <= MAX_ATTACH_CHARS) {
            try {
                val dir = File(ctx.cacheDir, "chatgpt").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val file = File(dir, name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "code.txt" })
                file.writeText(code)
                val uri: Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = URLConnection.guessContentTypeFromName(file.name) ?: "text/plain"
                    setPackage(PACKAGE)
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, message(name))
                    clipData = ClipData.newRawUri(file.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(share)
                return Outcome.Attached
            } catch (e: Exception) { /* ChatGPT refused the share: copy instead */ }
        }
        copy(ctx, name, code)
        open(ctx)
        return Outcome.Copied
    }

    /** Puts the prompt and the code on the clipboard. */
    fun copy(ctx: Context, name: String, code: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Code for ChatGPT", asText(name, code)))
    }

    /** Opens the ChatGPT app, or chatgpt.com when the app is not installed. */
    fun open(ctx: Context) {
        val launch = ctx.packageManager.getLaunchIntentForPackage(PACKAGE)
        val intent = launch ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://chatgpt.com"))
        runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
