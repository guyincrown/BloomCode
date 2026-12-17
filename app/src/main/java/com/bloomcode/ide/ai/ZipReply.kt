package com.bloomcode.ide.ai

import com.bloomcode.ide.data.ProjectFiles
import com.bloomcode.ide.data.ReadResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Reads the zip ChatGPT sent back and lines its changed files up with the project, ready to review and apply. */
object ZipReply {
    private const val MAX_FILES = 3000
    private const val MAX_TOTAL = 30L * 1024 * 1024

    fun parse(input: InputStream, project: ProjectFiles): ReplyParser.Parsed {
        val found = LinkedHashMap<String, ByteArray>()
        var total = 0L
        var skipped = 0
        ZipInputStream(input.buffered()).use { zip ->
            val buffer = ByteArray(8192)
            while (true) {
                val entry = zip.nextEntry ?: break
                val path = entry.name.replace('\\', '/').removePrefix("./").trimStart('/')
                val parts = path.split('/')
                if (entry.isDirectory || parts.first() == "__MACOSX" || parts.last() == ".DS_Store") continue
                if (parts.any { it == ".." || it in Skip } || Secret.containsMatchIn(path)) { skipped++; continue }
                val out = ByteArrayOutputStream()
                while (out.size() <= ProjectFiles.MAX_EDIT_BYTES) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                }
                total += out.size()
                check(total <= MAX_TOTAL && found.size < MAX_FILES) { "That zip is too big to import." }
                val bytes = out.toByteArray()
                if (bytes.size > ProjectFiles.MAX_EDIT_BYTES || bytes.take(8192).any { it == 0.toByte() }) skipped++
                else found[path] = bytes
            }
        }

        // ChatGPT sometimes wraps everything in one folder. Drop it unless the project really has that folder.
        val tops = found.keys.map { it.substringBefore('/', "") }.distinct()
        val top = tops.singleOrNull().orEmpty()
        val strip = if (top.isNotEmpty() && !File(project.root, top).isDirectory) top.length + 1 else 0

        val edits = LinkedHashMap<String, String>()
        val seen = LinkedHashMap<String, String>()
        val notes = LinkedHashMap<String, String>()
        for ((path, bytes) in found) {
            val rel = path.substring(strip)
            val target = File(project.root, rel)
            if (!project.inside(target) || target.isDirectory) { skipped++; continue }
            val text = String(bytes, Charsets.UTF_8)
            if (target.isFile) {
                val old = (ProjectFiles.read(target) as? ReadResult.Ok)?.text
                if (old == null) { skipped++; continue }
                if (old == text) continue
                seen[rel] = old
            }
            edits[rel] = text
            notes[rel] = ReplyParser.noteFor(project.root, rel, text)
        }
        val problem = when {
            skipped > 0 -> "Skipped $skipped file${if (skipped == 1) "" else "s"} (binary, too large or protected)."
            edits.isEmpty() -> "That zip has no changes compared with your project."
            else -> null
        }
        return ReplyParser.Parsed("", edits, seen, notes, problem)
    }
}
