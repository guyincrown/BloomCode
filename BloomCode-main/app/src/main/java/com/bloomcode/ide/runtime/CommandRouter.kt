package com.bloomcode.ide.runtime

import com.bloomcode.ide.rpc.JobKind

/** Decides how a terminal line is executed. Pure logic, unit-tested. */
sealed interface Route {
    data class Builtin(val name: String, val args: List<String>) : Route
    /** `node ...` – [args] are passed straight to the bundled Node.js. */
    data class Node(val args: List<String>, val kind: JobKind, val script: String?) : Route
    /** `npm ...` / `npx ...` – [tool] is "npm" or "npx". */
    data class Npm(val tool: String, val args: List<String>, val kind: JobKind) : Route
    /** Everything else goes to the Android system shell (/system/bin/sh). */
    data class Shell(val line: String) : Route
    data class Error(val message: String) : Route
}

object CommandRouter {
    private val builtins = setOf("cd", "clear", "cls", "history", "help", "export", "unset", "env", "exit")
    private val operators = listOf("|", "&&", "||", ";", ">", "<", "&", "`", "$(")

    /** Splits a command line like a POSIX shell for simple cases (quotes and backslash escapes). */
    fun tokenize(line: String): List<String> {
        val out = ArrayList<String>(); val cur = StringBuilder(); var q: Char? = null; var has = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                q != null -> if (c == q) q = null else if (c == '\\' && q == '"' && i + 1 < line.length) { i++; cur.append(line[i]) } else cur.append(c)
                c == '"' || c == '\'' -> { q = c; has = true }
                c == '\\' && i + 1 < line.length -> { i++; cur.append(line[i]); has = true }
                c.isWhitespace() -> if (has || cur.isNotEmpty()) { out += cur.toString(); cur.clear(); has = false }
                else -> cur.append(c)
            }
            i++
        }
        if (has || cur.isNotEmpty()) out += cur.toString()
        return out
    }

    fun hasShellOperators(line: String): Boolean {
        var q: Char? = null
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (q != null) { if (c == q) q = null }
            else if (c == '"' || c == '\'') q = c
            else for (op in operators) if (line.startsWith(op, i)) return true
            i++
        }
        return false
    }

    fun route(raw: String): Route {
        val line = raw.trim()
        if (line.isEmpty()) return Route.Builtin("noop", emptyList())
        val t = tokenize(line)
        if (t.isEmpty()) return Route.Builtin("noop", emptyList())
        val head = t[0]
        if (head in builtins) return Route.Builtin(head, t.drop(1))
        if (head == "node" || head == "npm" || head == "npx") {
            if (hasShellOperators(line)) return Route.Error("Pipes, redirects and && are not supported with $head. Run each command on its own line.")
        }
        return when (head) {
            "node" -> {
                val args = t.drop(1)
                val script = args.firstOrNull { !it.startsWith("-") }
                Route.Node(args, JobKind.Script, script)
            }
            "npm" -> Route.Npm("npm", t.drop(1), npmKind(t.drop(1)))
            "npx" -> Route.Npm("npx", t.drop(1), JobKind.Command)
            else -> Route.Shell(line)
        }
    }

    fun npmKind(args: List<String>): JobKind {
        val sub = args.firstOrNull { !it.startsWith("-") } ?: return JobKind.Command
        return when (sub) {
            "install", "i", "ci", "add", "update", "up", "uninstall", "remove", "rm" -> JobKind.NpmInstall
            "test", "t", "tst" -> JobKind.Test
            "start" -> JobKind.Script
            "run", "run-script" -> {
                val name = args.dropWhile { it != sub }.drop(1).firstOrNull { !it.startsWith("-") } ?: ""
                when { name.startsWith("build") || name == "compile" -> JobKind.Build; name.startsWith("test") -> JobKind.Test; else -> JobKind.Script }
            }
            else -> JobKind.Command
        }
    }

    /**
     * npm runs package.json scripts through /bin/sh and expects `node` on PATH, neither of which exists on Android.
     * For the common case (`"start": "node index.js"`) the script is resolved here and run directly with the bundled
     * Node. Returns null when the script is not a plain `node ...` command.
     */
    fun resolveNodeScript(scriptLine: String): List<String>? {
        if (hasShellOperators(scriptLine)) return null
        val t = tokenize(scriptLine)
        if (t.isEmpty() || t[0] != "node") return null
        return t.drop(1)
    }

    /** `npm start`, `npm run x`, `npm test` -> the script name, or null for any other npm command. */
    fun npmScriptName(args: List<String>): String? {
        val pos = args.filter { !it.startsWith("-") }
        return when (pos.firstOrNull()) {
            "start" -> "start"
            "test", "t", "tst" -> "test"
            "run", "run-script" -> pos.getOrNull(1)
            else -> null
        }
    }
}
