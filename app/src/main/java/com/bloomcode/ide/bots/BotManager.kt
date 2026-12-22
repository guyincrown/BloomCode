package com.bloomcode.ide.bots

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** Runs user bots (Node/Python) inside an Alpine rootfs via proot. The project folder is bind-mounted at /app, so edits apply on restart. */
object BotManager {
    // Unverified URLs: check they still resolve. Only arm64 is supported.
    // Tried in order. The first is a static build; the second is a dynamic build that also needs libtalloc.
    const val PROOT_URL = "https://github.com/mkalmousli/proot-static-binaries/releases/latest/download/proot-aarch64-musl"
    const val PROOT_URL2 = "https://raw.githubusercontent.com/codeplugs/proot-rootfs-android/refs/heads/main/proot/aarch64/proot"
    const val TALLOC_URL2 = "https://raw.githubusercontent.com/codeplugs/proot-rootfs-android/refs/heads/main/proot/aarch64/libtalloc.so.2"
    const val ROOTFS_URL = "https://dl-cdn.alpinelinux.org/alpine/v3.21/releases/aarch64/alpine-minirootfs-3.21.5-aarch64.tar.gz"
    enum class St { Stopped, Running, Restarting }
    class Cfg(val dir: String, val cmd: String, val env: String, val auto: Boolean, val boot: Boolean)

    val status = MutableStateFlow<Map<String, St>>(emptyMap())
    class Line(val t: Long, val s: String)
    val logs = MutableStateFlow<Map<String, List<Line>>>(emptyMap())
    val startedAt = ConcurrentHashMap<String, Long>()
    val setup = MutableStateFlow("")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val procs = ConcurrentHashMap<String, Process>()
    private val gen = ConcurrentHashMap<String, Int>()
    private var next = 0
    private val ansi = Regex("\u001B\\[[0-9;?]*[A-Za-z]")

    fun installed(c: Context) = File(c.filesDir, "alpine/usr/bin/node").exists() && File(c.filesDir, "proot").exists()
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
        File(dir, "package.json").exists() -> "[ -d node_modules ] || npm install --no-audit --no-fund; " +
            (listOf("index.js", "bot.js", "main.js").firstOrNull { File(dir, it).exists() }?.let { "node /app/$it" } ?: "npm start")
        File(dir, "requirements.txt").exists() -> "pip install -q --break-system-packages -r requirements.txt; python3 /app/${listOf("main.py", "bot.py").firstOrNull { File(dir, it).exists() } ?: "main.py"}"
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
    private fun mark(id: String, s: St) { status.value = status.value + (id to s) }

    /** Some phones break getcwd() under proot. Probe both seccomp modes once, remember the one that works. */
    private fun works(c: Context, mode: String): Boolean = try {
        val p = spawn(c, "/bin/busybox pwd -P", null, emptyMap(), mode)
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor() == 0 && out.trim() == "/root"
    } catch (e: Exception) { false }
    private fun modeOf(c: Context): String {
        val p = prefs(c)
        p.getString("proot_mode", null)?.let { return it }
        val m = listOf("noseccomp", "seccomp").firstOrNull { works(c, it) }
        p.edit().putString("proot_mode", m ?: "noseccomp").putBoolean("cwd_broken", m == null).apply()
        return m ?: "noseccomp"
    }
    fun cwdBroken(c: Context) = prefs(c).getBoolean("cwd_broken", false)

    private fun spawn(c: Context, cmd: String, dir: String?, env: Map<String, String>, mode: String = modeOf(c), tag: String? = null): Process {
        val b = c.filesDir; val tmp = File(b, "tmp").also { it.mkdirs() }
        val a = mutableListOf(File(b, "proot").path, "--link2symlink", "-0", "--kill-on-exit", "-r", File(b, "alpine").canonicalPath, "-b", "/dev", "-b", "/proc", "-b", "/sys")
        if (dir != null) a += listOf("-b", "${File(dir).canonicalPath}:/app", "-w", "/app") else a += listOf("-w", "/root")
        a += listOf("/usr/bin/env", "-i", "HOME=/root", "PATH=/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin", "TERM=dumb", "LANG=C.UTF-8", "PYTHONUNBUFFERED=1", "PYTHONPATH=/app") + (if (tag != null) listOf("BLOOMBOT=$tag") else emptyList()) + (if (mode == "x" || cwdBroken(c)) listOf("PYTHONSAFEPATH=1") else emptyList()) +
            env.map { "${it.key}=${it.value}" } + listOf("/bin/sh", "-c", cmd)
        val pb = ProcessBuilder(a).redirectErrorStream(true)
        if (tag != null) pb.environment()["BLOOMBOT"] = tag
        pb.environment()["PROOT_TMP_DIR"] = tmp.path; pb.environment()["LD_LIBRARY_PATH"] = File(b, "lib").path; if (mode == "noseccomp") pb.environment()["PROOT_NO_SECCOMP"] = "1"
        return pb.start()
    }
    private fun parseEnv(s: String) = s.lines().mapNotNull { l ->
        val i = l.indexOf('='); val k = l.substringBefore('=').trim()
        if (i > 0 && Regex("[A-Za-z_][A-Za-z0-9_]*").matches(k)) k to l.substring(i + 1).trim().removeSurrounding("\"") else null
    }.toMap()

    private fun download(url: String, to: File) {
        val cn = URL(url).openConnection() as HttpURLConnection
        cn.instanceFollowRedirects = true; cn.connectTimeout = 20000; cn.readTimeout = 30000
        check(cn.responseCode == 200) { "HTTP ${cn.responseCode} for $url" }
        cn.inputStream.use { i -> to.outputStream().use { i.copyTo(it) } }
        to.setReadable(true, false)
    }

    fun install(c: Context) {
        scope.launch {
            try {
                check(android.os.Build.SUPPORTED_ABIS.first() == "arm64-v8a") { "Only 64-bit ARM phones are supported" }
                val b = c.filesDir; val root = File(b, "alpine"); val proot = File(b, "proot")
                if (!proot.exists()) {
                    setup.value = "Downloading proot…"
                    try { download(PROOT_URL, proot) } catch (e: Exception) {
                        proot.delete(); setup.value = "Trying backup proot…"
                        download(PROOT_URL2, proot); download(TALLOC_URL2, File(File(b, "lib").also { it.mkdirs() }, "libtalloc.so.2"))
                    }
                    proot.setExecutable(true, false)
                }
                check(proot.length() > 100_000) { "proot download looks wrong" }
                if (!File(root, "bin/busybox").exists()) {
                    setup.value = "Downloading Alpine Linux…"
                    val tgz = File(b, "rootfs.tgz"); download(ROOTFS_URL, tgz); root.mkdirs()
                    setup.value = "Extracting…"
                    ProcessBuilder("tar", "-xzf", tgz.path, "-C", root.path).redirectErrorStream(true).start().let { it.inputStream.readBytes(); it.waitFor() }
                    tgz.delete()
                }
                check(File(root, "bin/busybox").exists()) { "Extraction failed" }
                File(root, "etc/resolv.conf").writeText("nameserver 8.8.8.8\nnameserver 1.1.1.1\n")
                setup.value = "Installing Node.js, Python, git (a few minutes)…"
                val p = spawn(c, "apk add --no-cache nodejs npm python3 py3-pip git", null, emptyMap())
                val out = p.inputStream.bufferedReader().readText()
                check(p.waitFor() == 0) { out.takeLast(300) }
                setup.value = "Ready"
            } catch (e: Exception) { setup.value = "Failed: ${e.message}" }
        }
    }

    fun start(c: Context, id: String) {
        val app = c.applicationContext
        val cf = cfg(app, id) ?: return
        if (gen.containsKey(id)) return
        val g = ++next; gen[id] = g
        app.startForegroundService(Intent(app, BotService::class.java))
        scope.launch {
            var wait = 3000L
            while (gen[id] == g) {
                val cur = cfg(app, id) ?: break // re-read each run so edited settings apply on restart
                if (cwdBroken(app)) log(id, "⚠ This phone breaks getcwd() in proot. Using a workaround; use absolute paths like /app/data."); mark(id, St.Running); startedAt[id] = System.currentTimeMillis(); log(id, "▶ ${cur.cmd}")
                val t0 = System.currentTimeMillis()
                val code = try {
                    val p = spawn(app, cur.cmd, cur.dir, parseEnv(cur.env), tag = id); procs[id] = p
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
