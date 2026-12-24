package com.bloomcode.ide.data

import android.content.Context
import com.bloomcode.ide.core.Redactor
import com.bloomcode.ide.hub.SecretGuard
import java.io.File

/** Which env file each project uses, and reading and writing it. */
object EnvStore {
    private const val MAX_BYTES = 256_000L
    private val SECRET_KEY = Regex("(?i)token|secret|passw|key|credential|webhook")
    private val TEMPLATE = Regex("(?i)\\.(example|sample|template|dist)$")

    private fun prefs(c: Context) = c.getSharedPreferences("envfiles", 0)

    fun selected(c: Context, id: String): String = prefs(c).getString(id, ".env") ?: ".env"
    fun select(c: Context, id: String, name: String) = prefs(c).edit().putString(id, name).apply()

    /** Env files in the project's top folder. */
    fun candidates(root: File): List<String> =
        root.listFiles()?.filter { it.isFile && EnvFile.isEnvName(it.name) }?.map { it.name }?.sorted().orEmpty()

    /** "" when the file does not exist yet; null when it is too large to edit safely. */
    fun read(root: File, name: String): String? {
        val f = File(root, name)
        return when {
            !f.isFile -> ""
            f.length() > MAX_BYTES -> null
            else -> runCatching { f.readText() }.getOrNull()
        }
    }

    /** Writes the file and makes sure Git ignores it, so tokens are not committed. */
    fun write(root: File, name: String, text: String) {
        File(root, name).writeText(text)
        if (!TEMPLATE.containsMatchIn(name)) SecretGuard.addToGitignore(root, name)
    }

    /** The variables from the project's selected env file. Secret-looking values are masked in logs from now on. */
    fun load(c: Context, id: String, root: File): Map<String, String> {
        val vars = EnvFile.toMap(read(root, selected(c, id)) ?: return emptyMap())
        vars.forEach { (k, v) -> if (SECRET_KEY.containsMatchIn(k)) Redactor.register(v) }
        return vars
    }

    /**
     * Moves variables typed into the old Bots tab fields into the env file. Those values used to override the file,
     * so they still do. Returns false when the file could not be written.
     */
    fun migrate(c: Context, id: String, root: File, legacy: String): Boolean = try {
        val name = selected(c, id)
        var text = read(root, name)
        if (text == null) false else {
            val old = EnvFile.toMap(legacy).filterValues { it.isNotBlank() }
            old.forEach { (k, v) -> text = EnvFile.set(text!!, k, v) }
            if (old.isNotEmpty()) write(root, name, text!!)
            true
        }
    } catch (e: Exception) { false }
}
