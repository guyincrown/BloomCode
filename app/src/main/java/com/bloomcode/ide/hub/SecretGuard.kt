package com.bloomcode.ide.hub

import com.bloomcode.ide.core.Redactor
import java.io.File

/** One possible secret. [masked] never contains the full value. [line] is 0 for a sensitive file name. */
class Finding(val file: String, val line: Int, val masked: String, val kind: String)

class SecretBlockedException(val findings: List<Finding>) :
    Exception("Commit blocked: possible secrets in " + findings.map { it.file }.distinct().take(3).joinToString(", "))

/** Pre-commit scan for local (JGit) and remote (GitHub API) commits. */
object SecretGuard {
    private const val MAX_BYTES = 1_000_000
    private val badName = Regex("(?i)(^\\.env(\\..*)?$|\\.env$|\\.pem$|\\.key$|\\.jks$|\\.keystore$|\\.p12$|^id_(rsa|ed25519|ecdsa)(\\.pub)?$|^credentials\\.json$)")
    private val templateName = Regex("(?i)\\.(example|sample|template|dist)$")
    // Quoted assignment of a long mixed value: password = "a8Kd93kLm2Qp7xZv"
    private val assignment = Regex("(?i)(token|secret|password|passwd|api[_-]?key)\\s*[=:]\\s*[\"']([A-Za-z0-9_\\-./+=]{16,})[\"']")

    fun isSensitiveName(path: String): Boolean {
        val n = path.substringAfterLast('/')
        return badName.containsMatchIn(n) && !templateName.containsMatchIn(n)
    }

    fun scanText(path: String, text: String): List<Finding> {
        val out = ArrayList<Finding>()
        if (isSensitiveName(path)) out += Finding(path, 0, "", "Sensitive file name")
        var n = 0
        for (line in text.lineSequence()) {
            n++
            if (line.length > 4000) continue
            for (m in Redactor.findStrong(line)) out += Finding(path, n, Redactor.mask(m), "Token")
            assignment.find(line)?.let { m ->
                val v = m.groupValues[2]
                if (v.any { it.isDigit() } && v.any { it.isLetter() }) out += Finding(path, n, Redactor.mask(v), "Hard-coded ${m.groupValues[1].lowercase()}")
            }
            if (out.size >= 40) break
        }
        return out
    }

    fun scanBytes(path: String, bytes: ByteArray): List<Finding> {
        if (bytes.size > MAX_BYTES || bytes.take(8192).any { it == 0.toByte() }) {
            return if (isSensitiveName(path)) listOf(Finding(path, 0, "", "Sensitive file name")) else emptyList()
        }
        return scanText(path, String(bytes, Charsets.UTF_8))
    }

    fun scanFile(root: File, path: String): List<Finding> {
        val f = File(root, path)
        if (!f.isFile) return if (isSensitiveName(path)) listOf(Finding(path, 0, "", "Sensitive file name")) else emptyList()
        return scanBytes(path, if (f.length() > MAX_BYTES) ByteArray(0) else f.readBytes())
    }

    /** Appends [path] to the project's .gitignore unless it is already listed. */
    fun addToGitignore(dir: File, path: String) {
        val f = File(dir, ".gitignore")
        val existing = if (f.exists()) f.readText() else ""
        if (existing.lines().any { it.trim() == path }) return
        f.appendText((if (existing.isNotEmpty() && !existing.endsWith("\n")) "\n" else "") + path + "\n")
    }
}
