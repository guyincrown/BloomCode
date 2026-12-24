package com.bloomcode.ide.forge.workspace

import com.bloomcode.ide.forge.data.EventType
import com.bloomcode.ide.forge.data.FlowKind
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.bloomcode.ide.forge.data.Bot
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Every project is a real folder on disk (filesDir/projects/<id>). This is the one place that touches those files:
 * listing, reading, writing and every file-manager operation. Paths are always project-relative with '/' separators.
 */
object Workspace {
    private lateinit var root: File

    /** Folders that are never exported, zipped or copied to another app (they are rebuilt by npm / pip). */
    private val SKIP = setOf("node_modules", "__pycache__", ".git", ".venv", "venv")
    /** Files that hold secrets or local data and never leave the phone inside an export. */
    private val PRIVATE = setOf(".env", "data.json")

    fun init(ctx: Context) { root = File(ctx.filesDir, "projects").also { it.mkdirs() } }

    class Entry(val name: String, val path: String, val dir: Boolean, val size: Long, val modified: Long)

    fun dir(botId: String): File = File(root, botId).also { it.mkdirs() }
    fun hasProject(botId: String): Boolean = File(root, botId).isDirectory

    /** Resolves a project-relative path and refuses anything that would escape the project folder. */
    fun resolve(botId: String, rel: String): File {
        val base = dir(botId).canonicalFile
        val f = File(base, rel.trim('/')).canonicalFile
        require(f.path == base.path || f.path.startsWith(base.path + File.separator)) { "Path is outside the project" }
        return f
    }

    fun relOf(botId: String, f: File): String =
        f.canonicalFile.relativeTo(dir(botId).canonicalFile).path.replace(File.separatorChar, '/')

    fun exists(botId: String, rel: String): Boolean = try { resolve(botId, rel).exists() } catch (_: Exception) { false }

    fun list(botId: String, rel: String): List<Entry> {
        val d = try { resolve(botId, rel) } catch (_: Exception) { return emptyList() }
        val kids = d.listFiles() ?: return emptyList()
        return kids.map { Entry(it.name, relOf(botId, it), it.isDirectory, if (it.isFile) it.length() else 0L, it.lastModified()) }
            .sortedWith(compareByDescending<Entry> { it.dir }.thenBy { it.name.lowercase() })
    }

    fun count(botId: String): Int = dir(botId).walkTopDown().onEnter { it.name !in SKIP }.count { it.isFile }

    // ------------------------------------------------------------------------------------------------------ text

    fun read(botId: String, rel: String): String = resolve(botId, rel).readText()

    fun write(botId: String, rel: String, text: String) {
        val f = resolve(botId, rel)
        f.parentFile?.mkdirs()
        f.writeText(text)
    }

    /** Text files up to ~1.5 MB without NUL bytes open in the editor; everything else is treated as binary. */
    fun isText(botId: String, rel: String): Boolean {
        val f = try { resolve(botId, rel) } catch (_: Exception) { return false }
        if (!f.isFile || f.length() > 1_500_000L) return false
        val buf = ByteArray(minOf(4096L, f.length()).toInt())
        val n = f.inputStream().use { it.read(buf) }
        for (i in 0 until maxOf(n, 0)) if (buf[i].toInt() == 0) return false
        return true
    }

    // ------------------------------------------------------------------------------------------- file operations

    fun safeName(n: String): String {
        val c = n.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return if (c.isEmpty() || c == "." || c == "..") "untitled" else c
    }

    private fun uniqueChild(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 2
        while (true) { f = File(dir, "$stem ($i)$ext"); if (!f.exists()) return f; i++ }
    }

    /** Creates the file (and any folders in a path like src/utils/a.ts). Existing files are never overwritten. */
    fun createFile(botId: String, dirRel: String, name: String, text: String = ""): String {
        val parts = name.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        require(parts.isNotEmpty()) { "Give the file a name" }
        var dir = resolve(botId, dirRel)
        for (p in parts.dropLast(1)) dir = File(dir, safeName(p))
        val f = File(dir, safeName(parts.last()))
        require(!f.exists()) { "“${f.name}” already exists" }
        f.parentFile?.mkdirs(); f.writeText(text)
        return relOf(botId, f)
    }

    fun createDir(botId: String, dirRel: String, name: String): String {
        var dir = resolve(botId, dirRel)
        val parts = name.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        require(parts.isNotEmpty()) { "Give the folder a name" }
        for (p in parts) dir = File(dir, safeName(p))
        require(!dir.exists()) { "“${dir.name}” already exists" }
        dir.mkdirs()
        return relOf(botId, dir)
    }

    fun rename(botId: String, rel: String, newName: String): String {
        val src = resolve(botId, rel)
        val dst = File(src.parentFile, safeName(newName))
        if (dst.path == src.path) return rel
        require(!dst.exists()) { "“${dst.name}” already exists" }
        require(src.renameTo(dst)) { "Couldn't rename" }
        return relOf(botId, dst)
    }

    fun delete(botId: String, rel: String) {
        val f = resolve(botId, rel)
        require(f.path != dir(botId).canonicalPath) { "Can't delete the project root" }
        f.deleteRecursively()
    }

    /** Moves a file to another project-relative path (used when a feature is renamed). */
    fun move(botId: String, fromRel: String, toRel: String) {
        val src = resolve(botId, fromRel); val dst = resolve(botId, toRel)
        if (src.path == dst.path || !src.exists()) return
        dst.parentFile?.mkdirs()
        if (!src.renameTo(dst)) { src.copyRecursively(dst, overwrite = true); src.deleteRecursively() }
    }

    fun copyInto(botId: String, rels: List<String>, destDirRel: String, cut: Boolean): Int {
        val dest = resolve(botId, destDirRel)
        require(dest.isDirectory) { "Pick a folder to paste into" }
        var n = 0
        for (r in rels) {
            val src = resolve(botId, r)
            if (!src.exists()) continue
            // A folder can't go into itself.
            if (src.isDirectory && (dest.path == src.path || dest.path.startsWith(src.path + File.separator))) continue
            if (cut && src.parentFile?.canonicalPath == dest.path) continue
            val target = uniqueChild(dest, src.name)
            if (cut) { if (!src.renameTo(target)) { src.copyRecursively(target, overwrite = false); src.deleteRecursively() } }
            else src.copyRecursively(target, overwrite = false)
            n++
        }
        return n
    }

    fun duplicate(botId: String, rel: String): String {
        val src = resolve(botId, rel)
        val target = uniqueChild(src.parentFile ?: dir(botId), src.name)
        src.copyRecursively(target, overwrite = false)
        return relOf(botId, target)
    }

    // -------------------------------------------------------------------------------------------------- importing

    fun displayName(ctx: Context, uri: Uri): String {
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) { val n = c.getString(0); if (!n.isNullOrBlank()) return n }
            }
        } catch (_: Exception) {}
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    /** Copies one picked file into [destRel]. An existing file with the same name is kept (the copy gets “(2)”). */
    fun importFile(ctx: Context, botId: String, destRel: String, uri: Uri): String {
        val target = uniqueChild(resolve(botId, destRel), safeName(displayName(ctx, uri)))
        target.parentFile?.mkdirs()
        ctx.contentResolver.openInputStream(uri)!!.use { input -> FileOutputStream(target).use { input.copyTo(it) } }
        return relOf(botId, target)
    }

    /** Extracts a picked .zip straight into [destRel]. Returns how many files were written. */
    fun importZip(ctx: Context, botId: String, destRel: String, uri: Uri): Int {
        val dest = resolve(botId, destRel).also { it.mkdirs() }
        return ctx.contentResolver.openInputStream(uri)!!.use { extractStream(it, dest) }
    }

    /** Copies a whole picked folder (Storage Access Framework tree) into [destRel]. */
    fun importTree(ctx: Context, botId: String, destRel: String, tree: Uri): Int {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val rootUri = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
        var name = "folder"
        ctx.contentResolver.query(rootUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.let { name = it }
        }
        val dest = uniqueChild(resolve(botId, destRel), safeName(name)).also { it.mkdirs() }
        return copyTree(ctx, tree, rootId, dest)
    }

    private fun copyTree(ctx: Context, tree: Uri, docId: String, dest: File): Int {
        var n = 0
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
        val found = ArrayList<Triple<String, String, String>>()
        ctx.contentResolver.query(kids, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) found.add(Triple(c.getString(0), c.getString(1) ?: "file", c.getString(2) ?: ""))
        }
        for ((id, name, mime) in found) {
            if (name in SKIP) continue
            val clean = safeName(name)
            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                n += copyTree(ctx, tree, id, File(dest, clean).also { it.mkdirs() })
            } else {
                val src = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                try {
                    ctx.contentResolver.openInputStream(src)?.use { input -> FileOutputStream(File(dest, clean)).use { input.copyTo(it) } }
                    n++
                } catch (_: Exception) {}
            }
        }
        return n
    }

    // ----------------------------------------------------------------------------------------------------- zipping

    private fun extractStream(input: InputStream, destDir: File): Int {
        var n = 0
        val base = destDir.canonicalFile
        ZipInputStream(input).use { z ->
            var e: ZipEntry? = z.nextEntry
            while (e != null) {
                val name = e.name
                if (!name.startsWith("__MACOSX")) {
                    val out = File(base, name).canonicalFile
                    // Zip-slip guard: an entry like ../../x must never land outside the destination.
                    if (out.path == base.path || out.path.startsWith(base.path + File.separator)) {
                        if (e.isDirectory) out.mkdirs()
                        else { out.parentFile?.mkdirs(); FileOutputStream(out).use { z.copyTo(it) }; n++ }
                    }
                }
                z.closeEntry(); e = z.nextEntry
            }
        }
        return n
    }

    /** Extracts a zip that already lives in the project. [toFolder] puts it in a new folder named after the zip. */
    fun extract(botId: String, zipRel: String, destDirRel: String, toFolder: Boolean): Int {
        val zip = resolve(botId, zipRel)
        var dest = resolve(botId, destDirRel)
        if (toFolder) dest = uniqueChild(dest, zip.nameWithoutExtension)
        dest.mkdirs()
        return zip.inputStream().use { extractStream(it, dest) }
    }

    private fun addToZip(z: ZipOutputStream, file: File, entryName: String, skipPrivate: Boolean) {
        if (file.isDirectory) {
            if (file.name in SKIP) return
            val kids = file.listFiles() ?: return
            if (kids.isEmpty()) { z.putNextEntry(ZipEntry("$entryName/")); z.closeEntry() }
            for (k in kids) addToZip(z, k, "$entryName/${k.name}", skipPrivate)
        } else {
            if (skipPrivate && file.name in PRIVATE) return
            z.putNextEntry(ZipEntry(entryName)); file.inputStream().use { it.copyTo(z) }; z.closeEntry()
        }
    }

    /** Zips the selected files/folders into a new archive next to them. Returns its relative path. */
    fun zip(botId: String, rels: List<String>, destDirRel: String): String {
        val dest = resolve(botId, destDirRel)
        val first = resolve(botId, rels.first())
        val stem = if (rels.size == 1) first.name else "archive"
        val out = uniqueChild(dest, "$stem.zip")
        ZipOutputStream(FileOutputStream(out)).use { z ->
            for (r in rels) { val f = resolve(botId, r); addToZip(z, f, f.name, skipPrivate = false) }
        }
        return relOf(botId, out)
    }

    fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "bot" }

    /** The whole project as a .zip for sharing. Secrets (.env) and local data are left out. */
    fun exportZip(ctx: Context, bot: Bot, flat: Boolean = false): File {
        val out = File(File(ctx.cacheDir, "exports").apply { mkdirs() }, slug(bot.name) + ".zip")
        ZipOutputStream(FileOutputStream(out)).use { z ->
            val top = if (flat) "" else slug(bot.name) + "/"
            for (k in dir(bot.id).listFiles().orEmpty()) addToZip(z, k, "$top${k.name}", skipPrivate = true)
            // Starter files (entry point, runtime, package.json…) are added here, only where the project has none of its own.
            for ((path, text) in Scaffold.all(bot)) {
                if (exists(bot.id, path)) continue
                z.putNextEntry(ZipEntry("$top$path")); z.write(text.toByteArray()); z.closeEntry()
            }
        }
        return out
    }

    /** Copies the project into [dest] (a folder another app can read). node_modules stays where it is. */
    fun copyTo(bot: Bot, dest: File) {
        val botId = bot.id
        dest.mkdirs()
        fun walk(src: File, dst: File) {
            for (k in src.listFiles().orEmpty()) {
                if (k.name in SKIP) continue
                val t = File(dst, k.name)
                if (k.isDirectory) { t.mkdirs(); walk(k, t) } else k.copyTo(t, overwrite = true)
            }
        }
        walk(dir(botId), dest)
        // Starter files the project doesn't have are created in the run folder only (never inside the project itself).
        for ((path, text) in Scaffold.all(bot)) {
            val t = File(dest, path)
            if (!exists(botId, path) && !t.exists()) { t.parentFile?.mkdirs(); t.writeText(text) }
        }
        // A run folder from an earlier version keeps its old entry point, which may lack On Member Leave.
        if (bot.flows.any { it.kind == FlowKind.Event && it.event == EventType.MemberLeave }) {
            for (path in Scaffold.entryPoints) File(dest, path).let { t -> if (t.isFile) Scaffold.upgrade(path, t.readText())?.let { t.writeText(it) } }
        }
    }

    /**
     * Writes the starter files (entry point, runtime, package.json, config.json…) into the project itself, only the ones it does not
     * have yet, so the bot can be started from BloomCode's terminal. Returns how many files were added.
     */
    fun addStarterFiles(bot: Bot): Int {
        var n = 0
        for ((path, text) in Scaffold.all(bot)) {
            if (exists(bot.id, path)) continue
            write(bot.id, path, text); n++
        }
        return n
    }

    fun deleteProject(botId: String) { File(root, botId).deleteRecursively() }
}
