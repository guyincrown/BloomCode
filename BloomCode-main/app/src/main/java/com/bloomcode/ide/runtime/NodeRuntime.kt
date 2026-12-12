package com.bloomcode.ide.runtime

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import com.bloomcode.ide.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipInputStream

class ExitInfo(val code: Int?, val stopped: Boolean) { val ok get() = !stopped && code == 0 }

interface NodeJobListener {
    fun onOutput(stderr: Boolean, text: String)
    fun onExit(info: ExitInfo)
}

class NodeJobHandle internal constructor(private val runtime: NodeRuntime, internal val slot: Int, val id: Long) {
    @Volatile internal var pid = 0
    @Volatile internal var stopRequested = false
    @Volatile var finished = false
        internal set
    fun stop() { stopRequested = true; if (pid != 0) Process.killProcess(pid) }
}

/**
 * IDE-process client for the Node.js host processes. Up to [SLOTS] jobs run concurrently, one per ":nodeN" process.
 * The runtime is the nodejs-mobile build of Node 18 (see docs/RUNTIME.md); it is only present when
 * scripts/fetch-node-runtime.sh ran before the Gradle build.
 */
class NodeRuntime(private val ctx: Context) {
    companion object {
        const val SLOTS = 4
        private val hosts = arrayOf(NodeHost0::class.java, NodeHost1::class.java, NodeHost2::class.java, NodeHost3::class.java)
        private const val RUNTIME_VERSION = 1
    }

    private val main = Handler(Looper.getMainLooper())
    private val busy = BooleanArray(SLOTS)
    private val ids = AtomicLong(1)

    val nodeBundled: Boolean get() = BuildConfig.NODE_BUNDLED
    val runtimeDir = File(ctx.filesDir, "runtime")
    val home = File(ctx.filesDir, "node-home")
    val npmCli get() = File(runtimeDir, "npm/bin/npm-cli.js")
    val npxCli get() = File(runtimeDir, "npm/bin/npx-cli.js")
    private val prelude get() = File(runtimeDir, "prelude.js")
    val npmBundled: Boolean get() = try { ctx.assets.list("runtime")?.contains("npm.zip") == true } catch (e: Exception) { false }
    fun freeSlots() = busy.count { !it }

    /** Copies the prelude and unpacks npm from assets (once per runtime version). Throws with a readable message. */
    @Synchronized fun prepare() {
        runtimeDir.mkdirs(); home.mkdirs(); File(ctx.cacheDir, "node-tmp").mkdirs(); File(ctx.filesDir, "node-jobs").mkdirs()
        ctx.assets.open("runtime/prelude.js").use { i -> prelude.outputStream().use { o -> i.copyTo(o) } }
        val marker = File(runtimeDir, "npm.version")
        if (npmBundled && (!npmCli.exists() || marker.readTextOrNull() != "$RUNTIME_VERSION:${BuildConfig.VERSION_NAME}")) {
            File(runtimeDir, "npm").deleteRecursively()
            ctx.assets.open("runtime/npm.zip").use { raw ->
                ZipInputStream(raw.buffered()).use { z ->
                    var e = z.nextEntry
                    while (e != null) {
                        val out = File(runtimeDir, e.name)
                        if (!out.canonicalPath.startsWith(runtimeDir.canonicalPath + File.separator)) throw IllegalStateException("Unsafe path in npm.zip")
                        if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); FileOutputStream(out).use { z.copyTo(it) } }
                        e = z.nextEntry
                    }
                }
            }
            marker.writeText("$RUNTIME_VERSION:${BuildConfig.VERSION_NAME}")
        }
    }

    private fun File.readTextOrNull() = try { readText() } catch (e: Exception) { null }

    fun baseEnv(npmRegistry: String, runScripts: Boolean): Map<String, String> = mapOf(
        "HOME" to home.absolutePath,
        "TMPDIR" to File(ctx.cacheDir, "node-tmp").absolutePath,
        "PATH" to "/system/bin:/system/xbin",
        "LANG" to "en_US.UTF-8",
        "npm_config_cache" to File(ctx.filesDir, "npm-cache").absolutePath,
        "npm_config_userconfig" to File(home, ".npmrc").absolutePath,
        "npm_config_prefix" to File(home, "global").absolutePath,
        "npm_config_registry" to npmRegistry,
        "npm_config_script_shell" to "/system/bin/sh",
        "npm_config_ignore_scripts" to (!runScripts).toString(),
        "npm_config_update_notifier" to "false",
        "npm_config_fund" to "false",
        "npm_config_audit" to "false",
        "npm_config_color" to "false",
    )

    /**
     * Starts `node <args>` in [cwd]. [env] must already contain everything the job needs; the host never inherits the
     * IDE's environment. Returns null (after calling [listener].onExit) when no slot or runtime is available.
     */
    fun start(args: List<String>, cwd: File, env: Map<String, String>, listener: NodeJobListener): NodeJobHandle? {
        if (!nodeBundled) { fail(listener, "Node.js is not bundled in this build. Run scripts/fetch-node-runtime.sh and rebuild (see README)."); return null }
        val slot = synchronized(busy) { val i = busy.indexOfFirst { !it }; if (i >= 0) busy[i] = true; i }
        if (slot < 0) { fail(listener, "All $SLOTS Node.js process slots are in use. Stop a running process first."); return null }
        try { prepare() } catch (e: Exception) { release(slot); fail(listener, "Could not prepare the Node.js runtime: ${e.message}"); return null }

        val id = ids.getAndIncrement()
        val handle = NodeJobHandle(this, slot, id)
        val exitFile = File(ctx.filesDir, "node-jobs/$id.exit").also { it.delete() }
        val fullEnv = HashMap(env).apply { put("BLOOM_EXIT_FILE", exitFile.absolutePath) }
        val envArr = fullEnv.flatMap { listOf(it.key, it.value) }.toTypedArray()
        val argv = (listOf("-r", prelude.absolutePath) + args).toTypedArray()
        var done = false
        var conn: ServiceConnection? = null

        fun finish(code: Int?) {
            if (done) return
            done = true
            handle.finished = true
            val fileCode = exitFile.readTextOrNull()?.trim()?.toIntOrNull()
            exitFile.delete()
            try { conn?.let { ctx.unbindService(it) } } catch (_: Exception) {}
            release(slot)
            listener.onExit(ExitInfo(if (handle.stopRequested) null else (code ?: fileCode), handle.stopRequested))
        }

        val replyHandler = object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(msg: Message) {
                when (msg.what) {
                    NodeProtocol.MSG_STARTED -> { handle.pid = msg.arg1; if (handle.stopRequested) Process.killProcess(handle.pid) }
                    NodeProtocol.MSG_OUT -> listener.onOutput(msg.arg1 == 2, msg.data?.getString(NodeProtocol.KEY_TEXT).orEmpty())
                    NodeProtocol.MSG_EXIT -> finish(if (msg.arg2 == 1 && msg.arg1 >= 0) msg.arg1 else null)
                }
            }
        }
        val replyTo = Messenger(replyHandler)
        conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (handle.stopRequested) { finish(null); return }
                try {
                    val m = Message.obtain(null, NodeProtocol.MSG_RUN)
                    m.replyTo = replyTo
                    m.data = Bundle().apply {
                        putStringArray(NodeProtocol.KEY_ARGV, argv); putString(NodeProtocol.KEY_CWD, cwd.absolutePath); putStringArray(NodeProtocol.KEY_ENV, envArr)
                    }
                    Messenger(binder).send(m)
                } catch (e: Exception) { listener.onOutput(true, "Could not talk to the Node.js process: ${e.message}\n"); finish(null) }
            }
            // The host process ended (it kills itself after Node exits, or it was stopped/crashed).
            override fun onServiceDisconnected(name: ComponentName) { main.postDelayed({ finish(null) }, 100) }
            override fun onNullBinding(name: ComponentName) { finish(null) }
        }
        val ok = try { ctx.bindService(Intent(ctx, hosts[slot]), conn, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT) } catch (e: Exception) { false }
        if (!ok) { release(slot); fail(listener, "Could not start the Node.js process."); return null }
        return handle
    }

    private fun release(slot: Int) = synchronized(busy) { busy[slot] = false }
    private fun fail(l: NodeJobListener, msg: String) { main.post { l.onOutput(true, msg + "\n"); l.onExit(ExitInfo(127, false)) } }
}
