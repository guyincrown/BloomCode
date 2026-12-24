package com.bloomcode.ide.core

import java.util.concurrent.CopyOnWriteArraySet

/**
 * Removes secrets from any text that leaves the app's trust boundary (terminal logs, Rich Presence, error messages).
 * Two layers: exact values registered by the app (environment variables flagged secret, Git tokens) and
 * well-known token shapes.
 */
object Redactor {
    private val registered = CopyOnWriteArraySet<String>()
    private const val MASK = "••••••"

    private val patterns = listOf(
        // Discord bot token: base64(id).timestamp.hmac
        Regex("[A-Za-z0-9_-]{23,30}\\.[A-Za-z0-9_-]{6,7}\\.[A-Za-z0-9_-]{27,}"),
        Regex("gh[pousr]_[A-Za-z0-9]{30,}"),
        Regex("github_pat_[A-Za-z0-9_]{40,}"),
        // Discord webhook link: anyone holding it can post
        Regex("https://(?:(?:canary|ptb)\\.)?discord(?:app)?\\.com/api/(?:v\\d+/)?webhooks/\\d+/[\\w-]+"),
        Regex("(?i)(token|secret|password|passwd|api[_-]?key)\\s*[=:]\\s*[\"']?[A-Za-z0-9_\\-./+=]{12,}"),
    )

    fun register(value: String) { if (value.length >= 6) registered += value }
    fun replaceAll(values: Collection<String>) { registered.clear(); values.forEach { register(it) } }
    fun clear() = registered.clear()

    /** Values that are certainly secrets (registered values, Discord and GitHub token shapes). Used by the pre-commit guard. */
    fun findStrong(text: String): List<String> {
        val out = ArrayList<String>()
        for (s in registered) if (text.contains(s)) out += s
        for (p in patterns.dropLast(1)) p.findAll(text).forEach { out += it.value }
        return out
    }
    fun mask(secret: String) = secret.take(3) + MASK

    fun redact(text: String): String {
        if (text.isEmpty()) return text
        var out = text
        for (s in registered) if (out.contains(s)) out = out.replace(s, MASK)
        for (p in patterns) if (out.length >= 12) out = p.replace(out) { m ->
            // keep the "token=" prefix of the key/value pattern, mask only the value
            val v = m.value
            val eq = v.indexOfFirst { it == '=' || it == ':' }
            if (m.groupValues.isNotEmpty() && eq in 0 until v.length - 1 && p === patterns.last()) v.substring(0, eq + 1) + " " + MASK else MASK
        }
        return out
    }

    private val sensitiveFileName = Regex("(?i)(^\\.env(\\..*)?$|\\.env$|\\.pem$|\\.key$|\\.p12$|\\.jks$|^id_(rsa|ed25519|ecdsa)|credential|secret|\\.keystore$|\\.npmrc$)")
    fun isSensitiveFileName(name: String) = sensitiveFileName.containsMatchIn(name.substringAfterLast('/'))
}
