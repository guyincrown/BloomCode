package com.bloomcode.ide.data

import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Result of an extraction: how many files and folders were written. */
class ExtractResult(val files: Int, val folders: Int)

/**
 * Archive support for the file tree: zip/jar/apk, tar, tar.gz/tgz and single .gz files can be extracted,
 * files and folders can be compressed to zip. Everything is confined to the project folder and
 * contents are written straight into the target folder (no wrapper folder named after the archive).
 */
object Archives {
    private const val MAX_ENTRIES = 50_000
    private const val MAX_TOTAL_BYTES = 2L * 1024 * 1024 * 1024

    enum class Kind { ZIP, TAR, TAR_GZ, GZ }

    fun kindOf(f: File): Kind? {
        if (!f.isFile) return null
        val n = f.name.lowercase()
        return when {
            n.endsWith(".zip") || n.endsWith(".jar") || n.endsWith(".apk") || n.endsWith(".aar") -> Kind.ZIP
            n.endsWith(".tar.gz") || n.endsWith(".tgz") -> Kind.TAR_GZ
            n.endsWith(".tar") -> Kind.TAR
            n.endsWith(".gz") -> Kind.GZ
            else -> null
        }
    }

    fun isArchive(f: File) = kindOf(f) != null

    /** Extracts [archive] into [destDir] without creating any extra root folder. Existing files are overwritten. */
    fun extract(files: ProjectFiles, archive: File, destDir: File): ExtractResult {
        val kind = kindOf(archive) ?: throw IdeException("Not a supported archive (zip, tar, tar.gz, gz)")
        if (!destDir.isDirectory || !files.inside(destDir)) throw IdeException("Choose a folder inside the project")
        val sink = Sink(files, destDir)
        try {
            when (kind) {
                Kind.ZIP -> extractZip(archive, sink)
                Kind.TAR -> BufferedInputStream(archive.inputStream()).use { extractTar(it, sink) }
                Kind.TAR_GZ -> GZIPInputStream(BufferedInputStream(archive.inputStream())).use { extractTar(it, sink) }
                Kind.GZ -> {
                    val name = archive.name.dropLast(3).ifEmpty { "file" }
                    GZIPInputStream(BufferedInputStream(archive.inputStream())).use { sink.file(name, it) }
                }
            }
        } catch (e: IdeException) { throw e
        } catch (e: java.util.zip.ZipException) { throw IdeException("Archive is damaged or unsupported")
        } catch (e: java.io.EOFException) { throw IdeException("Archive is damaged or incomplete") }
        return ExtractResult(sink.fileCount, sink.folderCount)
    }

    private class Sink(val pf: ProjectFiles, val dest: File) {
        var fileCount = 0; var folderCount = 0; private var total = 0L
        private val destCanon = dest.canonicalPath

        private fun target(rawName: String): File? {
            val name = rawName.replace('\\', '/').trimStart('/')
            if (name.isEmpty() || name == "." || name == "./") return null
            val parts = name.split('/').filter { it.isNotEmpty() && it != "." }
            if (parts.isEmpty()) return null
            if (parts.any { it == ".." || it.contains('\u0000') }) throw IdeException("Archive contains an unsafe path (\"$rawName\")")
            val t = parts.fold(dest) { d, p -> File(d, p) }
            val c = t.canonicalPath
            if (c != destCanon && !c.startsWith(destCanon + File.separator)) throw IdeException("Archive contains an unsafe path (\"$rawName\")")
            if (!pf.inside(t)) throw IdeException("Archive contains an unsafe path (\"$rawName\")")
            return t
        }

        private fun count() { if (fileCount + folderCount >= MAX_ENTRIES) throw IdeException("Archive has too many entries") }

        fun folder(name: String) {
            val t = target(name) ?: return
            if (t.isFile) throw IdeException("\"${t.name}\" is a file, cannot make a folder with that name")
            if (!t.isDirectory) { count(); if (!t.mkdirs()) throw IdeException("Could not create \"${t.name}\""); folderCount++ }
        }

        fun file(name: String, input: InputStream) {
            val t = target(name) ?: return
            count()
            if (t.isDirectory) throw IdeException("\"${t.name}\" is a folder, cannot overwrite it with a file")
            t.parentFile?.let { if (!it.isDirectory && !it.mkdirs()) throw IdeException("Could not create \"${it.name}\"") }
            t.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    total += n
                    if (total > MAX_TOTAL_BYTES) { out.flush(); throw IdeException("Archive is too large to extract (over 2 GB)") }
                    out.write(buf, 0, n)
                }
            }
            fileCount++
        }
    }

    private fun extractZip(archive: File, sink: Sink) {
        ZipFile(archive).use { zip ->
            for (e in zip.entries()) {
                if (e.isDirectory) sink.folder(e.name) else zip.getInputStream(e).use { sink.file(e.name, it) }
            }
        }
    }

    // ---- minimal tar reader (ustar, GNU long names, pax path) -------------------------------------------------------

    private fun extractTar(input: InputStream, sink: Sink) {
        val header = ByteArray(512)
        var longName: String? = null
        while (true) {
            if (!readFully(input, header)) return
            if (header.all { it == 0.toByte() }) return
            var name = str(header, 0, 100)
            val prefix = str(header, 345, 155)
            if (prefix.isNotEmpty() && String(header, 257, 5, Charsets.US_ASCII) == "ustar") name = "$prefix/$name"
            val size = octal(header, 124, 12)
            val type = header[156].toInt().toChar()
            when (type) {
                'L' -> { longName = String(readN(input, size), Charsets.UTF_8).trimEnd('\u0000', '\n'); skipPad(input, size); continue }
                'x' -> {
                    val data = String(readN(input, size), Charsets.UTF_8); skipPad(input, size)
                    Regex("\\d+ path=([^\\n]*)\\n").find(data)?.let { longName = it.groupValues[1] }
                    continue
                }
                'g' -> { readN(input, size); skipPad(input, size); continue }
            }
            val finalName = longName ?: name; longName = null
            when (type) {
                '5' -> sink.folder(finalName)
                '0', '\u0000', '7' -> {
                    sink.file(finalName, LimitedStream(input, size)); skipPad(input, size)
                }
                else -> { skipN(input, size); skipPad(input, size) } // links, devices: ignored on purpose
            }
        }
    }

    private class LimitedStream(val src: InputStream, var left: Long) : InputStream() {
        override fun read(): Int { if (left <= 0) return -1; val b = src.read(); if (b >= 0) left--; return b }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = src.read(b, off, minOf(len.toLong(), left).toInt()); if (n > 0) left -= n; return n
        }
        override fun close() { while (left > 0 && skip(left) > 0) {} }
    }

    private fun readFully(i: InputStream, b: ByteArray): Boolean {
        var o = 0
        while (o < b.size) { val n = i.read(b, o, b.size - o); if (n < 0) return if (o == 0) false else throw java.io.EOFException(); o += n }
        return true
    }
    private fun readN(i: InputStream, n: Long): ByteArray { val b = ByteArray(n.toInt()); if (n > 0 && !readFully(i, b)) throw java.io.EOFException(); return b }
    private fun skipN(i: InputStream, n: Long) { var left = n; while (left > 0) { val s = i.skip(left); if (s <= 0) { if (i.read() < 0) throw java.io.EOFException(); left-- } else left -= s } }
    private fun skipPad(i: InputStream, size: Long) { val pad = (512 - size % 512) % 512; if (pad > 0) skipN(i, pad) }
    private fun str(b: ByteArray, off: Int, len: Int): String { var e = off; while (e < off + len && b[e] != 0.toByte()) e++; return String(b, off, e - off, Charsets.UTF_8) }
    private fun octal(b: ByteArray, off: Int, len: Int): Long {
        if (b[off].toInt() and 0x80 != 0) { var v = 0L; for (k in 1 until len) v = (v shl 8) or (b[off + k].toLong() and 0xFF); return v }
        val s = str(b, off, len).trim(); return if (s.isEmpty()) 0 else s.toLong(8)
    }

    // ---- compress ---------------------------------------------------------------------------------------------------

    /**
     * Zips [items] (files and/or folders) into [zipFile]. Entries are stored relative to their parent folder, and a
     * folder's own name is kept only when it is one of several items; compressing a single folder stores its contents
     * directly, so unzipping never produces an extra root folder.
     */
    fun zip(files: ProjectFiles, items: List<File>, zipFile: File) {
        if (items.isEmpty()) throw IdeException("Nothing to compress")
        items.forEach { if (!files.inside(it)) throw IdeException("Outside the project") }
        val flatten = items.size == 1 && items[0].isDirectory
        val tmp = File(zipFile.parentFile, ".${zipFile.name}.bloomtmp")
        try {
            ZipOutputStream(tmp.outputStream().buffered()).use { out ->
                val zipCanon = zipFile.canonicalPath; val tmpCanon = tmp.canonicalPath
                fun add(f: File, entry: String) {
                    if (f.canonicalPath == zipCanon || f.canonicalPath == tmpCanon) return
                    if (f.isDirectory) {
                        if (entry.isNotEmpty()) { out.putNextEntry(ZipEntry("$entry/").also { it.time = f.lastModified() }); out.closeEntry() }
                        f.listFiles().orEmpty().sortedBy { it.name }.forEach { add(it, if (entry.isEmpty()) it.name else "$entry/${it.name}") }
                    } else {
                        out.putNextEntry(ZipEntry(entry).also { it.time = f.lastModified() })
                        f.inputStream().use { it.copyTo(out) }; out.closeEntry()
                    }
                }
                if (flatten) add(items[0], "") else items.forEach { add(it, it.name) }
            }
            if (zipFile.exists()) zipFile.delete()
            if (!tmp.renameTo(zipFile)) throw IdeException("Could not write ${zipFile.name}")
        } finally { if (tmp.exists()) tmp.delete() }
    }

    // ---- properties -------------------------------------------------------------------------------------------------

    class Info(val path: String, val isDir: Boolean, val bytes: Long, val files: Int, val folders: Int, val modified: Long, val perms: String)

    fun info(files: ProjectFiles, f: File): Info {
        var bytes = 0L; var fc = 0; var dc = 0
        if (f.isDirectory) f.walkTopDown().forEach { if (it == f) return@forEach; if (it.isDirectory) dc++ else { fc++; bytes += it.length() } }
        else bytes = f.length()
        val perms = (if (f.canRead()) "r" else "-") + (if (f.canWrite()) "w" else "-") + (if (f.canExecute()) "x" else "-")
        return Info(if (f == files.root) "/" else files.rel(f), f.isDirectory, bytes, fc, dc, f.lastModified(), perms)
    }

    fun setExecutable(f: File, on: Boolean) { if (!f.setExecutable(on, false)) throw IdeException("Could not change permissions") }
}
