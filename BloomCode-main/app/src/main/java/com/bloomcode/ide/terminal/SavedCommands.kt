package com.bloomcode.ide.terminal

import android.app.Application
import java.io.File

/** Commands the person pinned for a project (npm install, node index.js ...). One small text file per project. */
class SavedCommands(app: Application) {
    private val dir = File(app.filesDir, "saved-commands").apply { mkdirs() }

    private fun file(projectId: String) = File(dir, projectId.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".txt")

    fun list(projectId: String): List<String> =
        try { file(projectId).readLines().map { it.trim() }.filter { it.isNotEmpty() } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() }

    /** Returns the new list. Duplicates are ignored; at most 30 commands are kept. */
    fun add(projectId: String, command: String): List<String> {
        val c = command.trim().replace("\n", " ")
        val now = list(projectId)
        if (c.isEmpty() || c in now) return now
        return write(projectId, (now + c).takeLast(30))
    }

    fun remove(projectId: String, command: String): List<String> = write(projectId, list(projectId).filter { it != command })

    private fun write(projectId: String, items: List<String>): List<String> {
        try { file(projectId).writeText(items.joinToString("\n") + if (items.isEmpty()) "" else "\n") } catch (_: Exception) {}
        return items
    }
}
