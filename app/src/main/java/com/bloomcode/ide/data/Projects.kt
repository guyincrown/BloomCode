package com.bloomcode.ide.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class Project(val id: String, val name: String, val template: String, val createdAt: Long, val lastOpened: Long)

/**
 * Projects live in app-private storage so the terminal and Node.js can use real file paths. Import and export use the
 * Storage Access Framework, so BloomCode needs no storage permission at all.
 */
class ProjectRepository(private val context: Context) {
    val root = File(context.filesDir, "projects").apply { mkdirs() }
    private val metaFile = File(context.filesDir, "projects.json")

    fun dir(p: Project) = File(root, p.id)

    @Synchronized fun list(): List<Project> {
        val arr = try { JSONArray(if (metaFile.exists()) metaFile.readText() else "[]") } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { JSONArray() }
        val known = (0 until arr.length()).map { arr.getJSONObject(it) }.map {
            Project(it.getString("id"), it.getString("name"), it.optString("template", "blank"), it.optLong("created"), it.optLong("opened"))
        }.filter { File(root, it.id).isDirectory }
        return known.sortedByDescending { it.lastOpened }
    }

    @Synchronized private fun save(list: List<Project>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("template", it.template).put("created", it.createdAt).put("opened", it.lastOpened)) }
        val tmp = File(metaFile.parentFile, "projects.tmp"); tmp.writeText(arr.toString())
        if (!tmp.renameTo(metaFile)) { metaFile.delete(); tmp.renameTo(metaFile) }
    }

    fun validateName(name: String): String {
        val n = name.trim()
        if (n.isEmpty()) throw IdeException("Enter a name")
        if (n.length > 40) throw IdeException("Name is too long (40 characters max)")
        if (n.any { it in "/\\:*?\"<>|" || it.isISOControl() }) throw IdeException("Name contains characters that are not allowed")
        return n
    }

    private fun uniqueId(name: String): String {
        val slug = name.lowercase().map { if (it.isLetterOrDigit()) it else '-' }.joinToString("").trim('-').replace(Regex("-+"), "-").ifEmpty { "project" }.take(32)
        var id = slug; var i = 2
        while (File(root, id).exists()) id = "$slug-${i++}"
        return id
    }

    @Synchronized fun create(name: String, templateId: String): Project {
        val n = validateName(name)
        if (list().any { it.name.equals(n, true) }) throw IdeException("A project named \"$n\" already exists")
        val t = Templates.byId(templateId)
        val id = uniqueId(n)
        val dir = File(root, id)
        if (!dir.mkdirs()) throw IdeException("Could not create the project folder")
        t.files.forEach { (path, content) -> File(dir, path).apply { parentFile?.mkdirs() }.writeText(content) }
        val now = System.currentTimeMillis()
        val p = Project(id, n, t.id, now, now)
        save(list() + p)
        return p
    }

    /** A project folder with no files, used as the target of `git clone`. */
    @Synchronized fun createEmpty(name: String): Project {
        val n = validateName(name)
        if (list().any { it.name.equals(n, true) }) throw IdeException("A project named \"$n\" already exists")
        val id = uniqueId(n)
        if (!File(root, id).mkdirs()) throw IdeException("Could not create the project folder")
        val now = System.currentTimeMillis()
        val p = Project(id, n, "blank", now, now)
        save(list() + p)
        return p
    }

    /**
     * Lists a folder that already exists in [root] (a BotForge project) as a normal project, so BloomCode's editor, Git, terminal and
     * Hub work on it. If it is already listed, only its name is kept in step.
     */
    @Synchronized fun adopt(id: String, name: String, template: String): Project? {
        if (!File(root, id).isDirectory) return null
        val shown = name.trim().filter { it !in "/\\:*?\"<>|" && !it.isISOControl() }.take(40).ifEmpty { "Bot project" }
        val all = list()
        val known = all.firstOrNull { it.id == id }
        if (known != null) {
            if (known.name == shown && known.template == template) return known
            val updated = known.copy(name = shown, template = template)
            save(all.map { if (it.id == id) updated else it })
            return updated
        }
        val now = System.currentTimeMillis()
        val p = Project(id, shown, template, now, now)
        save(all + p)
        return p
    }

    /** Drops a project from the list without touching its files (the owner of the folder deletes it). */
    @Synchronized fun forget(id: String) { save(list().filter { it.id != id }) }

    @Synchronized fun touch(id: String) { save(list().map { if (it.id == id) it.copy(lastOpened = System.currentTimeMillis()) else it }) }

    @Synchronized fun rename(id: String, newName: String) {
        val n = validateName(newName)
        if (list().any { it.id != id && it.name.equals(n, true) }) throw IdeException("A project named \"$n\" already exists")
        save(list().map { if (it.id == id) it.copy(name = n) else it })
    }

    @Synchronized fun delete(id: String) {
        File(root, id).deleteRecursively()
        save(list().filter { it.id != id })
    }

    // ---- import ----------------------------------------------------------------------------------------------

    private fun newImported(baseName: String): Pair<Project, File> {
        var n = baseName.trim().ifEmpty { "Imported project" }.take(36).filter { it !in "/\\:*?\"<>|" }
        val names = list().map { it.name.lowercase() }.toSet()
        var candidate = n; var i = 2
        while (candidate.lowercase() in names) candidate = "$n ${i++}"
        n = candidate
        val id = uniqueId(n)
        val dir = File(root, id).apply { mkdirs() }
        val now = System.currentTimeMillis()
        return Project(id, n, "blank", now, now) to dir
    }

    fun importZip(uri: Uri, displayName: String): Project {
        val (p, dir) = newImported(displayName.removeSuffix(".zip"))
        try {
            context.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw.buffered()).use { zin ->
                    var e: ZipEntry? = zin.nextEntry
                    var total = 0L
                    // If everything is inside one top-level folder, drop that folder.
                    val entries = ArrayList<Pair<String, ByteArray?>>()
                    while (e != null) {
                        val name = e.name.replace('\\', '/')
                        if (!e.isDirectory) {
                            val bytes = zin.readBytes(); total += bytes.size
                            if (total > 400L * 1024 * 1024) throw IdeException("Archive is larger than 400 MB")
                            entries += name to bytes
                        } else entries += name to null
                        e = zin.nextEntry
                    }
                    val tops = entries.map { it.first.trimStart('/').substringBefore('/', "") }.toSet()
                    val strip = tops.size == 1 && tops.first().isNotEmpty() && entries.all { it.first.contains('/') }
                    for ((name, data) in entries) {
                        val rel = (if (strip) name.substringAfter('/') else name).trimStart('/')
                        if (rel.isEmpty()) continue
                        val out = File(dir, rel)
                        if (!out.canonicalPath.startsWith(dir.canonicalPath + File.separator)) throw IdeException("Archive contains an unsafe path")
                        if (data == null) out.mkdirs() else { out.parentFile?.mkdirs(); out.writeBytes(data) }
                    }
                }
            } ?: throw IdeException("Could not open the file")
        } catch (t: Throwable) { dir.deleteRecursively(); throw if (t is IdeException || t is kotlinx.coroutines.CancellationException) t else IdeException("Import failed: ${t.message}") }
        synchronized(this) { save(list() + p) }
        return p
    }

    fun importFolder(tree: Uri): Project {
        val doc = DocumentFile.fromTreeUri(context, tree) ?: throw IdeException("Could not open the folder")
        val (p, dir) = newImported(doc.name ?: "Imported project")
        try { copyTree(doc, dir, intArrayOf(0)) } catch (t: Throwable) { dir.deleteRecursively(); throw if (t is IdeException || t is kotlinx.coroutines.CancellationException) t else IdeException("Import failed: ${t.message}") }
        synchronized(this) { save(list() + p) }
        return p
    }

    private fun copyTree(src: DocumentFile, dst: File, count: IntArray) {
        for (child in src.listFiles()) {
            val name = child.name ?: continue
            if (name == ".." || name.contains('/')) continue
            if (child.isDirectory) {
                if (name == "node_modules") continue
                copyTree(child, File(dst, name).apply { mkdirs() }, count)
            } else {
                if (++count[0] > 20_000) throw IdeException("Folder has more than 20,000 files")
                context.contentResolver.openInputStream(child.uri)?.use { i -> File(dst, name).outputStream().use { o -> i.copyTo(o) } }
            }
        }
    }

    // ---- export ----------------------------------------------------------------------------------------------

    /** Writes a ZIP of the project (without node_modules and .git objects excluded only for node_modules). */
    fun exportZip(p: Project, uri: Uri): Int {
        var n = 0
        context.contentResolver.openOutputStream(uri)?.use { raw ->
            ZipOutputStream(raw.buffered()).use { zout ->
                val base = dir(p)
                base.walkTopDown().onEnter { it.name != "node_modules" }.filter { it.isFile }.forEach { f ->
                    zout.putNextEntry(ZipEntry(f.relativeTo(base).path.replace(File.separatorChar, '/')))
                    f.inputStream().use { it.copyTo(zout) }; zout.closeEntry(); n++
                }
            }
        } ?: throw IdeException("Could not write the file")
        return n
    }

    fun exportFolder(p: Project, tree: Uri): Int {
        val target = DocumentFile.fromTreeUri(context, tree) ?: throw IdeException("Could not open the folder")
        val out = target.createDirectory(p.name) ?: throw IdeException("Could not create a folder in the chosen location")
        return copyOut(dir(p), out)
    }

    private fun copyOut(src: File, dst: DocumentFile): Int {
        var n = 0
        for (f in src.listFiles().orEmpty()) {
            if (f.isDirectory) { if (f.name == "node_modules") continue; val d = dst.createDirectory(f.name) ?: continue; n += copyOut(f, d) }
            else {
                val mime = if (f.extension in setOf("txt", "md", "js", "json", "html", "css", "ts", "py", "java", "kt", "c", "cpp", "h")) "text/plain" else "application/octet-stream"
                val d = dst.createFile(mime, f.name) ?: continue
                context.contentResolver.openOutputStream(d.uri)?.use { o -> f.inputStream().use { it.copyTo(o) } }; n++
            }
        }
        return n
    }
}
