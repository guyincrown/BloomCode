package com.bloomcode.ide.data

import java.io.File

class IdeException(message: String) : Exception(message)

class TreeRow(val file: File, val depth: Int, val isDir: Boolean, val expanded: Boolean, val dimmed: Boolean)

sealed interface ReadResult {
    class Ok(val text: String) : ReadResult
    class Refused(val reason: String) : ReadResult
}

/** File operations confined to one project directory. */
class ProjectFiles(val root: File) {
    val canonicalRoot: String = root.canonicalPath

    fun inside(f: File): Boolean = f.canonicalPath == canonicalRoot || f.canonicalPath.startsWith(canonicalRoot + File.separator)
    fun rel(f: File): String = f.relativeTo(root).path.replace(File.separatorChar, '/')

    private fun checkName(name: String): String {
        val n = name.trim()
        if (n.isEmpty()) throw IdeException("Enter a name")
        if (n == "." || n == ".." || n.any { it == '/' || it == '\\' || it == '\u0000' }) throw IdeException("Names cannot contain slashes")
        if (n.length > 120) throw IdeException("Name is too long")
        return n
    }

    fun flatten(expanded: Set<String>, showHidden: Boolean): List<TreeRow> {
        val out = ArrayList<TreeRow>()
        fun walk(dir: File, depth: Int) {
            val kids = dir.listFiles().orEmpty()
                .filter { showHidden || (it.name != ".git" && it.name != ".gradle") }
                .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
            for (k in kids) {
                val isDir = k.isDirectory
                val open = isDir && rel(k) in expanded
                out += TreeRow(k, depth, isDir, open, k.name == "node_modules" || k.name == ".git")
                if (open) walk(k, depth + 1)
            }
        }
        walk(root, 0)
        return out
    }

    /** [path] may include folders, e.g. "src/utils/db.js"; missing folders are created. */
    fun createFile(parent: File, path: String): File {
        val parts = path.trim().trim('/').split('/').map(::checkName)
        val f = parts.fold(parent) { dir, part -> File(dir, part) }
        if (!inside(f)) throw IdeException("Outside the project")
        if (f.exists()) throw IdeException("\"${f.name}\" already exists")
        f.parentFile?.mkdirs(); if (!f.createNewFile()) throw IdeException("Could not create the file")
        return f
    }

    /** A free name in [dir]: "a.js", then "a 2.js", "a 3.js"… */
    fun freeName(dir: File, name: String): File {
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        var f = File(dir, name); var i = 2
        while (f.exists()) f = File(dir, name.substring(0, dot) + " ${i++}" + name.substring(dot))
        return f
    }

    fun duplicate(f: File): File {
        if (f == root || !inside(f)) throw IdeException("Cannot duplicate this")
        val t = freeName(f.parentFile ?: root, f.name)
        f.copyRecursively(t)
        return t
    }

    /** Copies [f] into [destDir] under a free name (never overwrites). */
    fun copyTo(f: File, destDir: File): File {
        if (f == root || !inside(f)) throw IdeException("Cannot copy this")
        if (!destDir.isDirectory || !inside(destDir)) throw IdeException("Choose a folder inside the project")
        if (f.isDirectory && (destDir.canonicalPath + File.separator).startsWith(f.canonicalPath + File.separator)) throw IdeException("Cannot copy a folder into itself")
        val t = freeName(destDir, f.name)
        f.copyRecursively(t)
        return t
    }

    fun search(query: String): List<TreeRow> = root.walkTopDown()
        .onEnter { it.name != "node_modules" && it.name != ".git" }
        .filter { it.isFile && it.name.contains(query, ignoreCase = true) }
        .take(100).map { TreeRow(it, 0, false, false, false) }.toList()

    fun createFolder(parent: File, name: String): File {
        val f = name.trim().trim('/').split('/').map(::checkName).fold(parent) { dir, part -> File(dir, part) }
        if (!inside(f)) throw IdeException("Outside the project")
        if (f.exists()) throw IdeException("\"${f.name}\" already exists")
        if (!f.mkdirs()) throw IdeException("Could not create the folder")
        return f
    }

    fun rename(f: File, newName: String): File {
        if (f == root) throw IdeException("Cannot rename the project folder here")
        val t = File(f.parentFile, checkName(newName))
        if (t.exists()) throw IdeException("\"${t.name}\" already exists")
        if (!f.renameTo(t)) throw IdeException("Rename failed")
        return t
    }

    fun move(f: File, destDir: File): File {
        if (!destDir.isDirectory || !inside(destDir)) throw IdeException("Choose a folder inside the project")
        if (f.isDirectory && (destDir.canonicalPath + File.separator).startsWith(f.canonicalPath + File.separator)) throw IdeException("Cannot move a folder into itself")
        val t = File(destDir, f.name)
        if (t.exists()) throw IdeException("\"${f.name}\" already exists there")
        if (!f.renameTo(t)) { f.copyRecursively(t, false); f.deleteRecursively() }
        return t
    }

    fun delete(f: File) {
        if (f == root || !inside(f)) throw IdeException("Cannot delete this")
        if (!f.deleteRecursively()) throw IdeException("Could not delete \"${f.name}\"")
    }

    fun folders(): List<File> = listOf(root) + root.walkTopDown().onEnter { it.name != "node_modules" && it.name != ".git" }.filter { it.isDirectory && it != root }.toList()

    companion object {
        const val MAX_EDIT_BYTES = 2L * 1024 * 1024

        fun read(f: File): ReadResult {
            if (!f.isFile) return ReadResult.Refused("File not found")
            if (f.length() > MAX_EDIT_BYTES) return ReadResult.Refused("Too large to edit (${f.length() / 1024} KB; limit is 2 MB)")
            val bytes = f.readBytes()
            if (bytes.take(8192).any { it == 0.toByte() }) return ReadResult.Refused("Binary file: cannot be edited as text")
            return ReadResult.Ok(String(bytes, Charsets.UTF_8))
        }

        /** Writes via a temporary file so a crash never leaves a half-written source file. */
        fun write(f: File, text: String) {
            // Write through a symlink instead of replacing the link with a plain file.
            val target = f.canonicalFile
            val executable = target.isFile && target.canExecute()
            val tmp = File(target.parentFile, ".${target.name}.bloomtmp")
            tmp.writeText(text, Charsets.UTF_8)
            // The new file starts without the executable flag, so a saved script would stop running.
            if (executable) tmp.setExecutable(true, false)
            if (!tmp.renameTo(target)) { target.delete(); if (!tmp.renameTo(target)) { tmp.delete(); throw IdeException("Could not save ${f.name}") } }
        }
    }
}
