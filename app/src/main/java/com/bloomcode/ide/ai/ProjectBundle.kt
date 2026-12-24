package com.bloomcode.ide.ai

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.bloomcode.ide.data.ProjectFiles
import com.bloomcode.ide.data.ReadResult
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Files that usually hold passwords or keys. They are never listed, zipped or written by an AI reply. */
internal val Secret = Regex("(^|/)(\\.env[^/]*|[^/]*\\.(env|pem|key|jks|keystore|p12)|id_rsa[^/]*|[^/]*(credential|secret)[^/]*)$", RegexOption.IGNORE_CASE)
internal val Skip = setOf(".git", "node_modules", "build", "dist", ".gradle")

/** Packs the chosen project files and attaches them to a message in the ChatGPT app. No API and no sign-in. */
object ProjectBundle {
    const val PACKAGE = "com.openai.chatgpt"
    private const val MAX_ZIP_BYTES = 50L * 1024 * 1024
    private const val MAX_TEXT_BYTES = 2L * 1024 * 1024

    /** Sent with every attachment so the reply can be imported again. */
    const val NOTE = "The attachment holds files from my project. After making changes, give me a downloadable .zip " +
        "containing only the changed and new files, each complete. Keep the same relative paths, with no extra top-level folder. " +
        "Only if you cannot create a file, reply with each one between a line <<<FILE path>>> and a line <<<END>>>."

    fun installed(ctx: Context): Boolean = ctx.packageManager.getLaunchIntentForPackage(PACKAGE) != null

    fun open(ctx: Context): Boolean {
        val launch = ctx.packageManager.getLaunchIntentForPackage(PACKAGE) ?: return false
        return runCatching { ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    /** Writes [rels] into a zip, or into one text file when [asText] is set. Call off the main thread. */
    fun build(ctx: Context, root: File, rels: List<String>, asText: Boolean): File {
        val project = ProjectFiles(root)
        val files = rels.sorted().map { it to File(root, it) }.filter { (rel, f) -> f.isFile && project.inside(f) && !Secret.containsMatchIn(rel) }
        check(files.isNotEmpty()) { "Those files no longer exist." }
        val limit = if (asText) MAX_TEXT_BYTES else MAX_ZIP_BYTES
        check(files.sumOf { it.second.length() } <= limit) { "Too big. Select less than ${limit / 1024 / 1024} MB." }
        val dir = File(ctx.cacheDir, "chatgpt").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val name = root.name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "project" }
        val out = File(dir, if (asText) "$name.txt" else "$name.zip")
        if (asText) {
            var written = 0
            out.bufferedWriter().use { w ->
                for ((rel, f) in files) {
                    val text = (ProjectFiles.read(f) as? ReadResult.Ok)?.text ?: continue
                    w.write("<<<FILE $rel>>>\n$text\n<<<END>>>\n\n"); written++
                }
            }
            check(written > 0) { "None of those files are text. Use the zip instead." }
        } else {
            ZipOutputStream(out.outputStream().buffered()).use { zip ->
                for ((rel, f) in files) {
                    zip.putNextEntry(ZipEntry(rel))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        return out
    }

    /** Hands [file] to ChatGPT with [prompt]. Returns null on success, otherwise what to tell the user. */
    fun share(ctx: Context, file: File, prompt: String): String? {
        if (!installed(ctx)) return "Install the ChatGPT app to attach files."
        val message = listOf(prompt.trim(), NOTE).filter { it.isNotEmpty() }.joinToString("\n\n")
        // Backup in case the ChatGPT app drops the text and keeps only the attachment.
        runCatching { (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("BloomCode prompt", message)) }
        val uri: Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        for (type in listOf(if (file.extension == "zip") "application/zip" else "text/plain", "*/*")) {
            val send = Intent(Intent.ACTION_SEND).setType(type).setPackage(PACKAGE)
                .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, message)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            send.clipData = ClipData.newRawUri(file.name, uri)
            try { ctx.startActivity(send); return null } catch (_: ActivityNotFoundException) {} catch (_: SecurityException) {}
        }
        return "ChatGPT did not accept the file. Try \"Send as one text file\"."
    }
}
