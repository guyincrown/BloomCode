package com.bloomcode.ide.linux

import android.system.Os
import java.io.DataInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.zip.GZIPInputStream

/**
 * Unpacks the Debian root filesystem without proot or the system tar, which fail on some kernels.
 * Keeps symlinks and permissions. Android forbids hard links, so those become copies.
 */
object RootfsTar {
    fun extract(tgz: File, root: File, progress: (Int) -> Unit) {
        val base = root.canonicalFile
        DataInputStream(GZIPInputStream(tgz.inputStream().buffered(), 65536).buffered()).use { input ->
            val header = ByteArray(512)
            var longName: String? = null
            var longLink: String? = null
            var count = 0
            while (true) {
                input.readFully(header)
                if (header.all { it == 0.toByte() }) break
                val size = text(header, 124, 12).trim().ifEmpty { "0" }.toLong(8)
                val type = header[156].toInt().toChar()
                if (type == 'L' || type == 'K' || type == 'x' || type == 'g') {
                    val data = ByteArray(size.toInt()).also { input.readFully(it) }
                    skip(input, padding(size))
                    when (type) {
                        'L' -> longName = String(data).trimEnd('\u0000')
                        'K' -> longLink = String(data).trimEnd('\u0000')
                        'x' -> String(data).lineSequence().forEach { line ->
                            val pair = line.substringAfter(' ')
                            if (pair.startsWith("path=")) longName = pair.removePrefix("path=")
                            if (pair.startsWith("linkpath=")) longLink = pair.removePrefix("linkpath=")
                        }
                    }
                    continue
                }
                val prefix = if (text(header, 257, 6) == "ustar") text(header, 345, 155) else ""
                val name = clean(longName ?: (if (prefix.isEmpty()) "" else "$prefix/") + text(header, 0, 100))
                val link = longLink ?: text(header, 157, 100)
                val mode = text(header, 100, 8).trim().ifEmpty { "644" }.toInt(8) and "7777".toInt(8)
                longName = null
                longLink = null
                var unread = size
                if (name.isNotEmpty() && name != "dev" && !name.startsWith("dev/")) {
                    val out = File(base, name)
                    val parent = out.parentFile!!.apply { mkdirs() }.canonicalFile
                    check(parent == base || parent.path.startsWith(base.path + File.separator)) { "Unsafe path: $name" }
                    if (type != '5' && Files.exists(out.toPath(), LinkOption.NOFOLLOW_LINKS)) Files.delete(out.toPath())
                    when (type) {
                        '5' -> { out.mkdirs(); Os.chmod(out.path, mode or "700".toInt(8)) }
                        '2' -> Os.symlink(link, out.path)
                        '1' -> {
                            val source = File(base, clean(link))
                            Files.copy(source.toPath(), out.toPath(), LinkOption.NOFOLLOW_LINKS)
                        }
                        '0', '\u0000' -> {
                            out.outputStream().use { file ->
                                val buffer = ByteArray(65536)
                                while (unread > 0) {
                                    val n = minOf(unread, buffer.size.toLong()).toInt()
                                    input.readFully(buffer, 0, n)
                                    file.write(buffer, 0, n)
                                    unread -= n
                                }
                            }
                            Os.chmod(out.path, mode or "600".toInt(8))
                        }
                    }
                    if (++count % 200 == 0) progress(count)
                }
                skip(input, unread + padding(size))
            }
        }
    }

    private fun padding(size: Long) = (512 - size % 512) % 512

    private fun skip(input: DataInputStream, n: Long) {
        val buffer = ByteArray(8192)
        var left = n
        while (left > 0) {
            val step = minOf(left, buffer.size.toLong()).toInt()
            input.readFully(buffer, 0, step)
            left -= step
        }
    }

    private fun text(b: ByteArray, off: Int, len: Int): String {
        var end = off
        while (end < off + len && b[end] != 0.toByte()) end++
        return String(b, off, end - off)
    }

    private fun clean(path: String): String {
        val parts = path.split('/').filter { it.isNotEmpty() && it != "." }
        check(".." !in parts) { "Unsafe path: $path" }
        return parts.joinToString("/")
    }
}
