package com.bloomcode.ide.runtime

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bloomcode.ide.data.Project
import com.bloomcode.ide.data.SecretStore
import com.bloomcode.ide.editor.Language
import com.bloomcode.ide.rpc.IdeEvent
import com.bloomcode.ide.rpc.JobKind
import org.json.JSONObject
import java.io.File

/** One terminal per project. Commands really execute: node/npm in the bundled runtime, everything else in /system/bin/sh. */
class TerminalSession(
    val project: Project,
    val root: File,
    private val runner: JobRunner,
    private val secrets: SecretStore,
    private val emit: (IdeEvent) -> Unit,
) {
    val log = LogBuffer()
    var cwd by mutableStateOf(root)
        private set
    var running by mutableStateOf(false)
        private set
    val history = ArrayList<String>()
    private var job: RunningJob? = null
    private val sessionEnv = LinkedHashMap<String, String>()

    init {
        log.line(LineKind.Info, "BloomCode terminal · ${project.name}")
        log.line(LineKind.Info, "node and npm run on the bundled Node.js. Other commands use the Android shell (toybox). Type help.")
    }

    fun prompt(): String {
        val rel = cwd.relativeTo(root).path
        return if (rel.isEmpty()) "~" else "~/$rel"
    }

    fun submit(raw: String) {
        val line = raw.trim()
        if (line.isEmpty()) return
        if (running) { log.line(LineKind.Err, "A command is already running. Stop it first."); return }
        if (history.lastOrNull() != line) history.add(line)
        log.line(LineKind.Input, "${prompt()} $ $line")
        when (val r = CommandRouter.route(line)) {
            is Route.Builtin -> builtin(r)
            is Route.Error -> log.line(LineKind.Err, r.message)
            is Route.Node -> start { runner.runNode(r.kind, project, cwd, r.args, log, "Running node ${r.script ?: ""}".trim(), r.script, langOf(r.script) ?: Language.JAVASCRIPT, sessionEnv, ::done) }
            is Route.Npm -> npm(r)
            is Route.Shell -> start { runner.runShell(project, cwd, r.line, log, ::done) }
        }
    }

    private fun langOf(name: String?) = name?.let { Language.fromFileName(it) }?.takeIf { it != Language.PLAIN }

    private fun done(@Suppress("UNUSED_PARAMETER") info: ExitInfo) { running = false; job = null }

    private fun start(block: () -> RunningJob?) {
        running = true
        val j = block()
        if (j == null) running = false else job = j
    }

    private fun npm(r: Route.Npm) {
        if (r.tool == "npm") {
            val name = CommandRouter.npmScriptName(r.args)
            if (name != null) {
                val scripts = try { JSONObject(File(cwd, "package.json").readText()).optJSONObject("scripts") } catch (e: Exception) { null }
                val body = scripts?.optString(name)?.takeIf { it.isNotEmpty() }
                if (body != null) {
                    val nodeArgs = CommandRouter.resolveNodeScript(body)
                    if (nodeArgs == null) {
                        log.line(LineKind.Err, "Script \"$name\" is `$body`.")
                        log.line(LineKind.Err, "BloomCode runs scripts of the form `node file.js ...` directly; Android has no /bin/sh with node on PATH. Run the individual commands yourself.")
                        return
                    }
                    log.line(LineKind.Info, "> node ${nodeArgs.joinToString(" ")}")
                    start { runner.runNode(r.kind, project, cwd, nodeArgs, log, "Running npm $name", nodeArgs.firstOrNull { !it.startsWith("-") }, Language.JAVASCRIPT, sessionEnv, ::done) }
                    return
                }
            }
        }
        start { runner.runNpm(r.tool, r.kind, project, cwd, r.args, log, "Running ${r.tool} ${r.args.firstOrNull() ?: ""}".trim(), ::done) }
    }

    private fun builtin(b: Route.Builtin) {
        when (b.name) {
            "noop" -> {}
            "clear", "cls" -> log.clear()
            "history" -> history.forEachIndexed { i, h -> log.line(LineKind.Out, "${i + 1}  $h") }
            "exit" -> log.line(LineKind.Info, "Use the Terminal tab's close controls; this session stays open.")
            "cd" -> {
                val target = b.args.firstOrNull() ?: "~"
                val dest = when {
                    target == "~" || target == "/" -> root
                    target.startsWith("~/") -> File(root, target.drop(2))
                    target.startsWith("/") -> File(target)
                    else -> File(cwd, target)
                }
                val canon = try { dest.canonicalFile } catch (e: Exception) { null }
                when {
                    canon == null || !canon.isDirectory -> log.line(LineKind.Err, "cd: no such directory: $target")
                    canon != root.canonicalFile && !canon.path.startsWith(root.canonicalPath + File.separator) -> log.line(LineKind.Err, "cd: the terminal is limited to this project's folder")
                    else -> cwd = canon
                }
            }
            "export" -> {
                if (b.args.isEmpty()) { log.line(LineKind.Out, sessionEnv.keys.joinToString("\n") { "$it=••••••" }.ifEmpty { "(no session variables)" }); return }
                for (a in b.args) {
                    val i = a.indexOf('=')
                    if (i <= 0) { log.line(LineKind.Err, "export: use NAME=value"); continue }
                    sessionEnv[a.substring(0, i)] = a.substring(i + 1)
                    com.bloomcode.ide.core.Redactor.register(a.substring(i + 1))
                }
                log.line(LineKind.Info, "Session variables are passed to node and npm. For permanent secrets use Bot > Configure or Project > Environment.")
            }
            "unset" -> b.args.forEach { sessionEnv.remove(it) }
            "env" -> {
                val names = secrets.env(project.id)
                if (names.isEmpty() && sessionEnv.isEmpty()) log.line(LineKind.Out, "(no variables)")
                names.forEach { log.line(LineKind.Out, "${it.key}=${if (it.secret) "••••••" else it.value}") }
                sessionEnv.keys.forEach { log.line(LineKind.Out, "$it=••••••  (session)") }
            }
            "help" -> HELP.lines().forEach { log.line(LineKind.Info, it) }
        }
    }

    fun stop() { job?.stop() }

    companion object {
        val HELP = """
Built-ins: cd, clear, history, export NAME=value, unset, env, help
node <file> [args]      run a script with the bundled Node.js
npm <command>           install, run, test … (scripts must be `node file.js`)
npx <package>           run a package binary
anything else           /system/bin/sh (ls, cat, cp, mv, mkdir, rm, grep, …)
Limits: pipes and && are not supported with node/npm. There is no python, java, gcc or git CLI; use the Git tab.
""".trimIndent()
    }
}
