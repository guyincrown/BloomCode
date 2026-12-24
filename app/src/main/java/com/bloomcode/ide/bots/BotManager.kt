package com.bloomcode.ide.bots

import android.content.Context
import android.content.Intent
import com.bloomcode.ide.data.EnvStore
import com.bloomcode.ide.linux.LinuxRuntime
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Runs user bots (Node/Python) inside the Debian runtime ([LinuxRuntime]). The project folder is bind-mounted at /app, so edits apply on restart. */
object BotManager {
    enum class St { Stopped, Running, Restarting }
    class Cfg(val dir: String, val cmd: String, val env: String, val auto: Boolean, val boot: Boolean)

    val status = MutableStateFlow<Map<String, St>>(emptyMap())
    class Line(val t: Long, val s: String)
    val logs = MutableStateFlow<Map<String, List<Line>>>(emptyMap())
    val startedAt = ConcurrentHashMap<String, Long>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val procs = ConcurrentHashMap<String, Process>()
    private val gen = ConcurrentHashMap<String, Int>()
    private var next = 0
    private val ansi = Regex("\u001B\\[[0-9;?]*[A-Za-z]")

    private fun prefs(c: Context) = c.getSharedPreferences("bots", 0)

    fun save(c: Context, id: String, dir: String, cmd: String, env: String, auto: Boolean, boot: Boolean) {
        val p = prefs(c)
        p.edit().putString("$id.dir", dir).putString("$id.cmd", cmd).putString("$id.env", env).putBoolean("$id.auto", auto).putBoolean("$id.boot", boot)
            .putStringSet("ids", (p.getStringSet("ids", emptySet()) ?: emptySet()) + id).apply()
    }
    fun cfg(c: Context, id: String): Cfg? {
        val p = prefs(c); val d = p.getString("$id.dir", null) ?: return null
        return Cfg(d, p.getString("$id.cmd", "") ?: "", p.getString("$id.env", "") ?: "", p.getBoolean("$id.auto", true), p.getBoolean("$id.boot", false))
    }
    fun bootIds(c: Context) = (prefs(c).getStringSet("ids", emptySet()) ?: emptySet()).filter { cfg(c, it)?.boot == true }
    fun defaultCmd(dir: File): String = when {
        File(dir, "index.html").exists() && !File(dir, "package.json").exists() && !File(dir, "requirements.txt").exists() ->
            "python3 -m http.server 8080 --bind 127.0.0.1"
        File(dir, "package.json").exists() -> "[ -d node_modules ] || npm install --no-audit --no-fund; " +
            (listOf("index.js", "bot.js", "main.js").firstOrNull { File(dir, it).exists() }?.let { "node /app/$it" } ?: "npm start")
        File(dir, "requirements.txt").exists() -> "pip install -q -r requirements.txt; python3 /app/${listOf("main.py", "bot.py").firstOrNull { File(dir, it).exists() } ?: "main.py"}"
        else -> listOf("main.py", "bot.py").firstOrNull { File(dir, it).exists() }?.let { "python3 /app/$it" }
            ?: listOf("index.js", "bot.js", "main.js").firstOrNull { File(dir, it).exists() }?.let { "node /app/$it" } ?: "node /app/index.js"
    }

    private fun log(id: String, line: String) {
        val l = ansi.replace(line, "")
        logs.value = logs.value + (id to ((logs.value[id] ?: emptyList()) + Line(System.currentTimeMillis(), l)).takeLast(1000))
    }
    fun clear(id: String) { logs.value = logs.value + (id to emptyList()) }
    /** Sends a line to the bot's stdin (readline/input() programs). */
    fun send(id: String, text: String) {
        val p = procs[id] ?: return
        log(id, "> $text")
        scope.launch { runCatching { p.outputStream.apply { write((text + "\n").toByteArray()); flush() } } }
    }
    private val installing = ConcurrentHashMap.newKeySet<String>()

    /** Runs a package install for this bot and shows the output in its console. */
    fun install(c: Context, id: String, dir: String, cmd: String) {
        val app = c.applicationContext
        if (!installing.add(id)) { log(id, "An install is already running"); return }
        scope.launch {
            log(id, "▶ $cmd")
            try {
                val p = spawn(app, cmd, dir, emptyMap(), "pkg-$id")
                p.inputStream.bufferedReader().forEachLine { log(id, it) }
                val code = p.waitFor()
                log(id, if (code == 0) "■ install finished" else "■ install failed with code $code")
            } catch (e: Exception) { log(id, "error: ${e.message}") }
            installing.remove(id)
        }
    }

    /** Memory in MB and total CPU ticks of every process belonging to this bot. */
    fun usage(id: String): Pair<Long, Long> {
        var kb = 0L
        var ticks = 0L
        File("/proc").listFiles()?.forEach { d ->
            if (d.name.toIntOrNull() == null) return@forEach
            runCatching {
                if ("BLOOMBOT=$id" !in String(File(d, "environ").readBytes(), Charsets.ISO_8859_1).split('\u0000')) return@runCatching
                File(d, "status").readLines().firstOrNull { it.startsWith("VmRSS:") }?.let { kb += it.filter(Char::isDigit).toLong() }
                val stat = File(d, "stat").readText().substringAfterLast(')').trim().split(' ')
                ticks += stat[11].toLong() + stat[12].toLong()
            }
        }
        return kb / 1024 to ticks
    }

    private fun mark(id: String, s: St) { status.value = status.value + (id to s) }

    /** True for start commands that serve a website rather than run a bot. */
    fun isWebServer(cmd: String) = Regex("http\\.server|http-server|live-server|\\bserve\\b|nginx|uvicorn|gunicorn|flask").containsMatchIn(cmd)

    /** Moves variables saved by the old token and "other variables" fields into the project's env file, once. */
    fun migrateEnv(c: Context, id: String) {
        val cf = cfg(c, id) ?: return
        if (cf.env.isBlank() || !EnvStore.migrate(c, id, File(cf.dir), cf.env)) return
        save(c, id, cf.dir, cf.cmd, "", cf.auto, cf.boot)
    }

    private fun spawn(c: Context, cmd: String, dir: String, env: Map<String, String>, tag: String): Process {
        val vars = linkedMapOf("PYTHONPATH" to "/app")
        vars.putAll(env)
        vars["BLOOMBOT"] = tag
        val pb = LinuxRuntime.command(c, listOf("/bin/sh", "-c", cmd), listOf("${File(dir).canonicalPath}:/app"), "/app", vars)
        pb.environment()["BLOOMBOT"] = tag
        return pb.start()
    }

    fun start(c: Context, id: String) {
        val app = c.applicationContext
        val cf = cfg(app, id) ?: return
        if (gen.containsKey(id)) return
        if (!LinuxRuntime.installed(app)) { log(id, "error: set up the Linux runtime in the Bots tab, then press Start"); return }
        migrateEnv(app, id)
        val g = ++next; gen[id] = g
        app.startForegroundService(Intent(app, BotService::class.java))
        scope.launch {
            var wait = 3000L
            while (gen[id] == g) {
                val cur = cfg(app, id) ?: break // re-read each run so edited settings apply on restart
                if (LinuxRuntime.cwdBroken(app)) log(id, "⚠ This phone breaks getcwd() in proot. Using a workaround; use absolute paths like /app/data."); mark(id, St.Running); startedAt[id] = System.currentTimeMillis(); log(id, "▶ ${cur.cmd}")
                val t0 = System.currentTimeMillis()
                val code = try {
                    val vars = EnvStore.load(app, id, File(cur.dir)) // read on every start, so edits apply on restart
                    val p = spawn(app, cur.cmd, cur.dir, vars, tag = id); procs[id] = p
                    p.inputStream.bufferedReader().forEachLine { log(id, it) }; p.waitFor()
                } catch (e: Exception) { log(id, "error: ${e.message}"); -1 }
                procs.remove(id)
                if (gen[id] != g) break
                log(id, "■ exited with code $code"); if (!cur.auto) break
                wait = if (System.currentTimeMillis() - t0 > 60_000) 3000 else minOf(wait * 2, 60_000)
                mark(id, St.Restarting); log(id, "restarting in ${wait / 1000}s"); delay(wait)
            }
            gen.remove(id, g); if (gen[id] == null) mark(id, St.Stopped)
            if (gen.isEmpty()) app.stopService(Intent(app, BotService::class.java))
        }
    }
    /** Kills every process started for this bot (proot, shell, python/node and anything they spawned), even orphans. */
    private fun killAll(id: String) {
        val me = android.os.Process.myPid()
        File("/proc").listFiles()?.forEach { d ->
            val pid = d.name.toIntOrNull() ?: return@forEach
            if (pid == me) return@forEach
            val env = try { File(d, "environ").readBytes() } catch (e: Exception) { return@forEach }
            if (String(env, Charsets.ISO_8859_1).split('\u0000').contains("BLOOMBOT=$id")) android.os.Process.killProcess(pid)
        }
    }
    fun stop(id: String) {
        gen.remove(id); mark(id, St.Stopped)
        scope.launch { procs[id]?.destroy(); killAll(id); delay(300); killAll(id); procs.remove(id) }
    }
    fun restart(c: Context, id: String) { gen.remove(id); mark(id, St.Stopped); scope.launch { procs[id]?.destroy(); killAll(id); delay(500); killAll(id); start(c, id) } }
}
