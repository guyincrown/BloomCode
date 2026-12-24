package com.bloomcode.ide.terminal

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bloomcode.ide.AppContainer
import com.bloomcode.ide.core.Redactor
import com.bloomcode.ide.data.EnvStore
import com.bloomcode.ide.data.IdeException
import com.bloomcode.ide.data.Project
import com.bloomcode.ide.git.ChangeKind
import com.bloomcode.ide.linux.LinuxRuntime
import com.bloomcode.ide.rpc.IdeEvent
import com.bloomcode.ide.rpc.JobKind
import com.bloomcode.ide.rpc.RpcManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue

enum class LineKind { Input, Output, Info, Error }

class TermLine(val text: String, val kind: LineKind)

/**
 * BloomCode's own terminal. Commands run in Debian ([LinuxRuntime]) once it is set up, and in Android's /system/bin/sh
 * (toybox tools) before that. The project folder is the working directory; the directory and exported variables carry over from one command to the next. `git` is built in
 * (JGit), because Android ships no git binary. Programs that need a real terminal (nano, vim, top) are not supported.
 * Without Debian, node, python and similar are missing; [needsTermux] spots them and the screen runs them in Termux.
 * Variables from the project's selected env file are passed to every command.
 */
class TerminalController(
    private val app: Application,
    private val c: AppContainer,
    private val scope: CoroutineScope,
) {
    val home: File = File(app.filesDir, "home").apply { mkdirs() }.canonicalFile
    private val bin: File = File(app.filesDir, "usr/bin").apply { mkdirs() }
    private val stateFile = File(app.cacheDir, "term-state")
    private val envFile = File(app.filesDir, "term-env.sh")
    private val historyFile = File(app.filesDir, "term-history")

    val lines = mutableStateListOf<TermLine>()
    /** Changes whenever a line is added, so the screen keeps scrolling to the end even when old lines are trimmed. */
    var tick by mutableIntStateOf(0); private set
    /** The unfinished output line (a prompt that is waiting for input, for example). */
    var current by mutableStateOf(""); private set
    var running by mutableStateOf(false); private set
    var cwd by mutableStateOf(home); private set
    /** Set when a command needs something that only Termux has; the screen offers to run it there. */
    var termuxSuggestion by mutableStateOf<String?>(null)
    /** Set when a command needs Debian and it is not installed yet; the screen offers to set it up. */
    var linuxSuggestion by mutableStateOf(false)

    /** Called before a command runs (save open files) and after it ends (refresh the file tree). */
    var beforeRun: suspend () -> Unit = {}
    var onFilesChanged: () -> Unit = {}

    private var root: File = home
    private var rootName: String? = null
    private var attachedId: String? = null
    private var proc: Process? = null
    private var stopped = false
    private val cur = StringBuilder()
    private var cr = false
    private val pending = ConcurrentLinkedQueue<String>()
    val history = ArrayList<String>()
    private var historyPos = 0

    init {
        loadHistory()
        info("BloomCode terminal. Type help for what works here.")
    }

    val prompt: String get() = "${shortPath(cwd)} $"

    private fun shortPath(f: File): String {
        val p = f.absolutePath
        val r = root.absolutePath
        val h = home.absolutePath
        val name = rootName ?: "~"
        return when {
            p == r -> name
            p.startsWith("$r/") -> name + p.removePrefix(r)
            p == h -> "~"
            p.startsWith("$h/") -> "~" + p.removePrefix(h)
            else -> p
        }
    }

    /** Points the terminal at the open project (or back at the home folder when none is open). */
    fun attach(project: Project?) {
        if (project?.id == attachedId) return
        if (running) return
        attachedId = project?.id
        root = if (project != null) c.projects.dir(project).canonicalFile else home
        rootName = project?.name
        cwd = root
        info(if (project != null) "Project: ${project.name}" else "No project open. Working in home.")
    }

    // ---- input ------------------------------------------------------------------------------------------------

    fun submit(raw: String) {
        if (running) { sendStdin(raw); return }
        val cmd = raw.trim()
        flushCurrent()
        addLine(TermLine("$prompt $raw", LineKind.Input))
        if (cmd.isEmpty()) return
        if (history.lastOrNull() != cmd) { history += cmd; saveHistory() }
        historyPos = history.size
        termuxSuggestion = null
        scope.launch { dispatch(cmd) }
    }

    fun historyPrev(): String? {
        if (history.isEmpty()) return null
        historyPos = (historyPos - 1).coerceAtLeast(0)
        return history[historyPos]
    }

    fun historyNext(): String {
        if (historyPos >= history.size - 1) { historyPos = history.size; return "" }
        historyPos++
        return history[historyPos]
    }

    fun clear() {
        lines.clear(); cur.setLength(0); current = ""; termuxSuggestion = null; tick++
    }

    /** True when [cmd] starts with a program that Android does not have (node, npm, python...) and only Termux provides. */
    fun needsTermux(cmd: String): Boolean {
        val first = firstWord(cmd)
        if (LinuxRuntime.installed(app) || (first in APT_WORDS && LinuxRuntime.supported())) return false
        return first in NEEDS_TERMUX && which(first) == null
    }

    /** Shows [cmd] as typed and says it goes to Termux, for commands started from the editor's Run action. */
    fun announceTermux(cmd: String) {
        flushCurrent()
        addLine(TermLine("$prompt $cmd", LineKind.Input))
        addLine(TermLine("${firstWord(cmd)} is not part of Android, so this runs in Termux.", LineKind.Info))
        if (history.lastOrNull() != cmd) { history += cmd; saveHistory() }
        historyPos = history.size
    }

    /** Clears the saved command history (the screen's output is untouched). */
    fun clearHistory() { history.clear(); historyPos = 0; runCatching { historyFile.delete() } }

    fun allText(): String = stripAnsi(lines.joinToString("\n") { it.text } + (if (current.isNotEmpty()) "\n$current" else ""))

    /** Ctrl+C: SIGINT to the command and everything it started, then SIGKILL if it ignores it. */
    fun interrupt() {
        val p = proc ?: return
        stopped = true
        val pid = pidOf(p)
        scope.launch(Dispatchers.IO) {
            if (pid > 0) {
                val all = descendants(pid) + pid
                all.reversed().forEach { runCatching { android.os.Process.sendSignal(it, 2) } }
                delay(1500)
                if (p.isAlive) {
                    all.forEach { runCatching { android.os.Process.killProcess(it) } }
                    p.destroyForcibly()
                }
            } else p.destroyForcibly()
        }
    }

    // ---- dispatch ---------------------------------------------------------------------------------------------

    private suspend fun dispatch(cmd: String) {
        val first = firstWord(cmd)
        when (first) {
            "clear", "cls" -> { clear(); return }
            "help" -> { help(); return }
            "history" -> { history.forEachIndexed { i, h -> addLine(TermLine("${i + 1}  $h", LineKind.Output)) }; return }
            "git" -> { runBuiltin { gitCommand(splitArgs(cmd).drop(1)) }; return }
        }
        val linux = LinuxRuntime.installed(app)
        if (!linux && first in APT_WORDS && LinuxRuntime.supported()) {
            addLine(TermLine("$first needs the Linux runtime. Tap \"Set up Linux\" below, then run it again.", LineKind.Info))
            linuxSuggestion = true
            return
        }
        if (linux && first in FULLSCREEN) {
            addLine(TermLine("$first needs a full-screen terminal, which this one is not. Edit the file in the Code tab.", LineKind.Info))
            return
        }
        if (needsTermux(cmd)) {
            addLine(TermLine("$first needs Termux: Android has no $first, so this terminal cannot run it.", LineKind.Info))
            addLine(TermLine("Tap \"Run in Termux\" below. Your project is copied there and the command runs in its folder.", LineKind.Info))
            termuxSuggestion = cmd
            return
        }
        runShell(cmd)
    }

    private fun help() {
        if (LinuxRuntime.installed(app)) {
            listOf(
                "DEBIAN LINUX (runs on this phone):",
                "  apt-get update, then apt-get install <package>. apt, dpkg, node, npm, python3, pip and git work too.",
                "  Commands run in the open project's folder. cd and export carry over to the next command.",
                "  While a command runs, what you type is sent to it (for example y to confirm). Ctrl+C stops it.",
                "  git here is the built-in one (uses your GitHub sign-in) when a command starts with git.",
                "  Variables from the project's env file are set for every command (menu > Environment variables).",
                "  To keep a server or bot running, use the Bots tab. Ports below 1024 cannot be used.",
                "  Full-screen programs such as nano and vim do not work here.",
            ).forEach { addLine(TermLine(it, LineKind.Info)) }
            return
        }
        listOf(
            "WORKS HERE (built-in terminal):",
            "  Shell: Android sh with toybox tools (ls, cat, cp, mv, rm, mkdir, grep, sed, find, head, tail, wc, sort, echo, pwd, cd, export).",
            "  Pipes, redirects, &&, ||, quotes and scripts run with sh. cd and export carry over to the next command.",
            "  Commands run in the open project's folder. Android cannot run files directly, so use: sh script.sh",
            "  git: init, clone, status, add, commit, push, pull, fetch, log, branch, checkout, remote, diff (built in).",
            "  Also: clear, history, help. Up/Down on the key row recall earlier commands (saved between sessions).",
            "  While a command runs, what you type is sent to it. Ctrl+C stops it and everything it started.",
            "NEEDS TERMUX (not part of Android):",
            "  node, npm, npx, yarn, pnpm, python, pip, pkg, apt, gcc, go, cargo, java, ruby, php, nano, vim and similar.",
            "  Type one and tap \"Run in Termux\", or use the menu. Complex full-screen programs only work inside Termux.",
            "  Install Termux and run the setup command once (menu > Termux setup command).",
        ).forEach { addLine(TermLine(it, LineKind.Info)) }
    }

    private fun jobStart(): String {
        val id = "term-${System.nanoTime()}"
        RpcManager.post(IdeEvent.JobStarted(id, JobKind.Command))
        return id
    }

    private suspend fun runBuiltin(block: suspend () -> String) {
        running = true; stopped = false
        val id = jobStart()
        var ok = false
        try {
            beforeRun()
            val out = withContext(Dispatchers.IO) { block() }
            if (out.isNotEmpty()) writeOut(out + "\n")
            ok = true
        } catch (e: IdeException) {
            addLine(TermLine(e.message ?: "git failed", LineKind.Error))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            addLine(TermLine(e.message ?: e.javaClass.simpleName, LineKind.Error))
        } finally {
            running = false
            RpcManager.post(IdeEvent.JobFinished(id, ok))
            onFilesChanged()
        }
    }

    private suspend fun runShell(cmd: String) {
        running = true; stopped = false
        val id = jobStart()
        var ok = false
        try {
            beforeRun()
            val code = withContext(Dispatchers.IO) { execute(cmd) }
            drain()
            flushCurrent()
            ok = code == 0
            when {
                stopped -> addLine(TermLine("^C", LineKind.Info))
                code == 127 && LinuxRuntime.installed(app) ->
                    addLine(TermLine("command not found. Try: apt-get install <package>", LineKind.Error))
                code == 127 -> {
                    addLine(TermLine("command not found. This terminal only has Android's shell tools; programs like node or python run in Termux.", LineKind.Error))
                    termuxSuggestion = cmd
                }
                code == 126 -> addLine(TermLine("exit 126: cannot execute. Android does not allow running project files directly; use: sh <file>  (scripts) or run it in Termux.", LineKind.Error))
                code != 0 -> addLine(TermLine("exit $code", LineKind.Error))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            drain(); flushCurrent()
            addLine(TermLine("Could not start the command: ${e.message ?: e.javaClass.simpleName}", LineKind.Error))
        } finally {
            proc = null
            running = false
            RpcManager.post(IdeEvent.JobFinished(id, ok, stopped))
            onFilesChanged()
        }
    }

    /** A folder that exists for the shell: on the phone, or only inside Debian (such as /opt/app). */
    private fun exists(f: File, linux: Boolean) = f.isDirectory || (linux && File(LinuxRuntime.root(app), f.path).isDirectory)

    /** Runs on an IO thread. Returns the exit code. */
    private suspend fun execute(cmd: String): Int {
        val linux = LinuxRuntime.installed(app)
        val shared = File(app.filesDir, "term").apply { mkdirs() }.canonicalFile
        // Debian keeps its own saved exports, so Android's PATH never leaks into it.
        val state = if (linux) File(shared, "state") else stateFile
        val exports = if (linux) File(shared, "env-linux.sh") else envFile
        val projectId = attachedId
        val fileVars = if (projectId != null) EnvStore.load(app, projectId, root) else emptyMap()
        state.delete()
        val dir = listOf(cwd, root, home).first { exists(it, linux) }
        val script = buildString {
            append("[ -f \"\$BLOOM_ENV\" ] && . \"\$BLOOM_ENV\" 2>/dev/null\n")
            // Colour for listings, but never when output is piped or redirected, so scripts stay clean.
            if (linux && cmd.none { it in "|>`" || it == '$' }) {
                append("shopt -s expand_aliases\n")
                append("alias ls='ls --color=always' grep='grep --color=always'\n")
            }
            append("{ ").append(cmd).append("\n}\n")
            append("__rc=\$?\n")
            // Env-file values are not saved with the exports: they are re-read from the file for every command.
            if (fileVars.isNotEmpty()) append("unset ").append(fileVars.keys.joinToString(" ")).append(" 2>/dev/null\n")
            append("{ echo \"\$__rc\"; pwd; } > \"\$BLOOM_STATE\" 2>/dev/null\n")
            append("export -p 2>/dev/null | grep -v -E '^(export|declare -x|typeset -x) (PWD|OLDPWD|SHLVL|_)[= ]' > \"\$BLOOM_ENV\" 2>/dev/null\n")
            append("exit \$__rc\n")
        }
        val own = mapOf("BLOOM_STATE" to state.path, "BLOOM_ENV" to exports.path, "BLOOM_PROJECT" to root.path)
        val pb = if (linux) {
            val env = LinkedHashMap<String, String>()
            env["HOME"] = home.path
            env["SHELL"] = "/bin/bash"
            env["TERM"] = "xterm-256color"
            env["FORCE_COLOR"] = "1"
            env.putAll(fileVars)
            env.putAll(own)
            LinuxRuntime.command(app, listOf("/bin/bash", "-c", script), listOf(root.path, home.path, shared.path), dir.path, env)
        } else {
            ProcessBuilder("/system/bin/sh", "-c", script).directory(dir).redirectErrorStream(true).also {
                val env = it.environment()
                env["HOME"] = home.absolutePath
                env["TMPDIR"] = app.cacheDir.absolutePath
                env["PATH"] = bin.absolutePath + ":" + (env["PATH"] ?: "/system/bin:/system/xbin")
                env["TERM"] = "dumb"
                env["LANG"] = "en_US.UTF-8"
                env["SHELL"] = "/system/bin/sh"
                env.putAll(fileVars)
                env.putAll(own)
            }
        }
        val p = pb.start()
        proc = p
        var flusher: Job? = null
        try {
            flusher = scope.launch { while (isActive) { delay(40); drain() } }
            val reader = p.inputStream.bufferedReader(Charsets.UTF_8)
            val buf = CharArray(4096)
            try {
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    pending.add(String(buf, 0, n))
                }
            } catch (_: java.io.IOException) {}
            val code = p.waitFor()
            readState(state)?.let { (rc, dirNow) ->
                val d = File(dirNow)
                if (exists(d, linux)) withContext(Dispatchers.Main) { cwd = d }
                return rc
            }
            return code
        } finally {
            flusher?.cancel()
            runCatching { p.outputStream.close() }
        }
    }

    private fun readState(file: File): Pair<Int, String>? = try {
        val l = file.readLines()
        val rc = l.getOrNull(0)?.trim()?.toIntOrNull()
        val d = l.getOrNull(1)?.trim()
        if (rc != null && !d.isNullOrEmpty()) rc to d else null
    } catch (_: Exception) { null }

    private fun sendStdin(text: String) {
        val shown = current + text
        cur.setLength(0); current = ""
        addLine(TermLine(shown, LineKind.Input))
        val p = proc ?: return
        scope.launch(Dispatchers.IO) {
            try { p.outputStream.write((text + "\n").toByteArray()); p.outputStream.flush() } catch (_: Exception) {}
        }
    }

    // ---- output buffer ----------------------------------------------------------------------------------------

    private fun drain() {
        val sb = StringBuilder()
        while (true) { sb.append(pending.poll() ?: break) }
        if (sb.isNotEmpty()) writeOut(sb.toString())
    }

    private fun writeOut(raw: String) {
        for (ch in raw) {
            if (ch == '\n') { cr = false; commitLine(); continue }
            if (cr) { cur.setLength(0); cr = false }
            when {
                ch == '\r' -> cr = true
                ch == '\t' -> cur.append("    ")
                ch >= ' ' || ch == '\u001B' || ch == '\u0007' -> cur.append(ch)
            }
        }
        current = Redactor.redact(keepColors(cur.toString()))
    }

    private fun commitLine() {
        addLine(TermLine(Redactor.redact(keepColors(cur.toString())), LineKind.Output))
        cur.setLength(0); current = ""
    }

    private fun flushCurrent() { if (cur.isNotEmpty()) commitLine() }

    private fun info(text: String) = addLine(TermLine(text, LineKind.Info))

    private fun addLine(l: TermLine) {
        lines.add(l)
        if (lines.size > MAX_LINES) repeat(500) { if (lines.isNotEmpty()) lines.removeAt(0) }
        tick++
    }

    // ---- history ----------------------------------------------------------------------------------------------

    private fun loadHistory() {
        try {
            if (historyFile.isFile) history.addAll(historyFile.readLines().filter { it.isNotBlank() }.takeLast(MAX_HISTORY))
        } catch (_: Exception) {}
        historyPos = history.size
    }

    private fun saveHistory() {
        while (history.size > MAX_HISTORY) history.removeAt(0)
        try { historyFile.writeText(history.joinToString("\n") + "\n") } catch (_: Exception) {}
    }

    // ---- git --------------------------------------------------------------------------------------------------

    private fun repoRoot(): File? = generateSequence(cwd) { it.parentFile }.firstOrNull { File(it, ".git").exists() }

    private fun gitCommand(args: List<String>): String {
        val git = c.git
        val sub = args.firstOrNull()
        val rest = args.drop(1)
        val dir = cwd
        if (sub == null || sub == "help" || sub == "--help") return "git: init, clone, status, add, commit, push, pull, fetch, log, branch, checkout, remote, diff"
        when (sub) {
            "init" -> { git.init(dir); return "Initialized repository in ${shortPath(dir)}" }
            "clone" -> {
                val url = rest.firstOrNull() ?: throw IdeException("Usage: git clone <https url> [folder]")
                val name = rest.getOrNull(1) ?: url.trimEnd('/').substringAfterLast('/').removeSuffix(".git").ifBlank { "repo" }
                val target = File(dir, name)
                if (target.exists() && (target.list()?.isNotEmpty() == true)) throw IdeException("$name already exists and is not empty")
                git.clone(url, target) { _, _ -> }
                return "Cloned into $name"
            }
        }
        val repo = repoRoot() ?: throw IdeException("Not a git repository. Run: git init")
        fun rel(p: String): String = File(dir, p).canonicalFile.relativeTo(repo.canonicalFile).path.ifEmpty { "." }
        return when (sub) {
            "status", "st" -> {
                val st = git.status(repo)
                val staged = st.changes.filter { it.staged }
                val other = st.changes.filter { !it.staged }
                fun letter(k: ChangeKind) = when (k) {
                    ChangeKind.Added -> "A"; ChangeKind.Modified -> "M"; ChangeKind.Removed -> "D"
                    ChangeKind.Untracked -> "?"; ChangeKind.Conflict -> "!"; ChangeKind.Missing -> "D"
                }
                buildString {
                    append("On branch ${st.branch ?: "(detached)"}")
                    if (st.ahead > 0 || st.behind > 0) append("  ahead ${st.ahead}, behind ${st.behind}")
                    if (!st.hasRemote) append("  (no remote)")
                    if (staged.isNotEmpty()) { append("\nStaged:"); staged.forEach { append("\n  ${letter(it.kind)}  ${it.path}") } }
                    if (other.isNotEmpty()) { append("\nChanges:"); other.forEach { append("\n  ${letter(it.kind)}  ${it.path}") } }
                    if (st.changes.isEmpty()) append("\nNothing to commit, working tree clean")
                }
            }
            "add" -> {
                val paths = rest.filter { !it.startsWith("-") || it == "-A" }
                if (paths.isEmpty()) throw IdeException("Usage: git add <file> or git add .")
                if (paths.any { it == "." || it == "-A" }) git.stageAll(repo) else git.stage(repo, paths.map { rel(it) })
                ""
            }
            "commit" -> {
                var all = false; var msg: String? = null
                var i = 0
                while (i < rest.size) {
                    val a = rest[i]
                    when {
                        a == "-a" -> all = true
                        a == "-am" -> { all = true; msg = rest.getOrNull(++i) }
                        a == "-m" -> msg = rest.getOrNull(++i)
                    }
                    i++
                }
                if (msg.isNullOrBlank()) throw IdeException("Usage: git commit -m \"message\"")
                if (all) git.stageAll(repo)
                "Committed " + git.commit(repo, msg)
            }
            "push" -> git.push(repo)
            "pull" -> git.pull(repo)
            "fetch" -> git.fetch(repo)
            "log" -> git.log(repo, 20).joinToString("\n") { "${it.id}  ${it.message}" }.ifEmpty { "No commits yet" }
            "branch" -> {
                if (rest.isEmpty()) git.branches(repo).filter { !it.remote }.joinToString("\n") { (if (it.current) "* " else "  ") + it.name }
                else if (rest[0] == "-d" && rest.size > 1) { git.deleteBranch(repo, rest[1]); "Deleted ${rest[1]}" }
                else { git.createBranch(repo, rest[0], false); "Created ${rest[0]}" }
            }
            "checkout", "switch" -> {
                if (rest.firstOrNull() == "-b" || rest.firstOrNull() == "-c") {
                    val n = rest.getOrNull(1) ?: throw IdeException("Usage: git checkout -b <name>")
                    git.createBranch(repo, n, true); "Switched to new branch $n"
                } else {
                    val n = rest.firstOrNull() ?: throw IdeException("Usage: git checkout <branch>")
                    git.checkout(repo, n); "Switched to $n"
                }
            }
            "remote" -> {
                if (rest.size >= 3 && rest[0] == "add") { git.setRemote(repo, rest[2]); "Remote set" }
                else git.status(repo).remoteUrl ?: "No remote. Use: git remote add origin <url>"
            }
            "diff" -> {
                val st = git.status(repo)
                val only = rest.firstOrNull { !it.startsWith("-") }?.let { rel(it) }
                val list = st.changes.filter { !it.staged && (only == null || it.path == only) }
                if (list.isEmpty()) "No changes" else list.joinToString("\n") { git.diff(repo, it) }
            }
            else -> throw IdeException("git $sub is not supported here")
        }
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    private fun which(name: String): File? =
        listOf(bin.absolutePath, "/system/bin", "/system/xbin", "/vendor/bin").map { File(it, name) }.firstOrNull { it.isFile && it.canExecute() }

    private fun pidOf(p: Process): Int = try {
        val field = p.javaClass.getDeclaredField("pid")
        field.isAccessible = true
        field.getInt(p)
    } catch (_: Throwable) { -1 }

    private fun descendants(root: Int): List<Int> {
        val children = HashMap<Int, MutableList<Int>>()
        File("/proc").listFiles()?.forEach { d ->
            val n = d.name.toIntOrNull() ?: return@forEach
            try {
                val stat = File(d, "stat").readText()
                val ppid = stat.substringAfterLast(')').trim().split(' ').getOrNull(1)?.toIntOrNull() ?: return@forEach
                children.getOrPut(ppid) { ArrayList() }.add(n)
            } catch (_: Exception) {}
        }
        val out = ArrayList<Int>()
        val queue = ArrayDeque<Int>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val p = queue.removeFirst()
            children[p]?.forEach { out.add(it); queue.add(it) }
        }
        return out
    }

    private fun splitArgs(s: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var quote = '\u0000'
        var has = false
        for (ch in s) {
            when {
                quote != '\u0000' -> if (ch == quote) quote = '\u0000' else sb.append(ch)
                ch == '"' || ch == '\'' -> { quote = ch; has = true }
                ch.isWhitespace() -> if (has || sb.isNotEmpty()) { out.add(sb.toString()); sb.setLength(0); has = false }
                else -> sb.append(ch)
            }
        }
        if (has || sb.isNotEmpty()) out.add(sb.toString())
        return out
    }

    private fun firstWord(cmd: String): String = cmd.trim().split(Regex("\\s+"))[0]

    private fun stripAnsi(s: String): String =
        if (s.indexOf('\u001B') < 0) s else s.replace(ANSI, "")

    /** Keeps colour codes and drops cursor movement and window titles. */
    private fun keepColors(s: String): String =
        if (s.indexOf('\u001B') < 0) s else s.replace(ANSI) { if (it.value.endsWith("m")) it.value else "" }

    /** Tab key: finishes the file name at the end of [input] as far as the matches agree. */
    fun complete(input: String): String {
        val word = input.substringAfterLast(' ')
        val dir = word.substringBeforeLast('/', "")
        val name = word.substringAfterLast('/')
        val base = when {
            word.startsWith("/") -> File(dir.ifEmpty { "/" })
            dir.isEmpty() -> cwd
            else -> File(cwd, dir)
        }
        val matches = base.listFiles()?.filter { it.name.startsWith(name) && (name.isNotEmpty() || !it.name.startsWith(".")) }.orEmpty()
        if (matches.isEmpty()) return input
        val common = matches.map { it.name }.reduce { a, b -> a.commonPrefixWith(b) }
        val end = if (matches.size == 1 && matches[0].isDirectory) "/" else ""
        if (matches.size > 1 && common == name) info(matches.map { it.name }.sorted().take(40).joinToString("  "))
        return input.dropLast(name.length) + common + end
    }

    companion object {
        private const val MAX_LINES = 4000
        private const val MAX_HISTORY = 500
        private val ANSI = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]|\u001B\\][^\u0007]*\u0007")
        private val APT_WORDS = setOf("apt", "apt-get", "apt-cache", "dpkg", "sudo")
        private val FULLSCREEN = setOf("nano", "vim", "vi")
        private val NEEDS_TERMUX = setOf(
            "node", "npm", "npx", "yarn", "pnpm", "bun", "deno", "tsc", "ts-node", "nodemon", "python", "python3", "pip", "pip3",
            "pkg", "apt", "apt-get", "nano", "vim", "vi", "gcc", "g++", "clang", "make", "cmake", "go", "cargo", "rustc",
            "java", "javac", "kotlinc", "ruby", "php", "perl", "lua", "ssh", "scp", "rsync", "wget",
        )
    }
}
