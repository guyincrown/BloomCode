package com.bloomcode.ide.runtime

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.bloomcode.ide.core.Redactor
import com.bloomcode.ide.data.AppSettings
import com.bloomcode.ide.data.Project
import com.bloomcode.ide.data.SecretStore
import com.bloomcode.ide.editor.Language
import com.bloomcode.ide.rpc.IdeEvent
import com.bloomcode.ide.rpc.JobKind
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class RunningJob(val id: Long, val kind: JobKind, private val stopper: () -> Unit) {
    @Volatile var stopRequested = false
    fun stop() { stopRequested = true; stopper() }
}

/**
 * The one place that starts processes. It builds the environment (including the project's encrypted variables),
 * routes output into a [LogBuffer] (redacted), keeps the foreground service alive, and reports start/finish to Rich
 * Presence. The terminal and the Discord bot screen both use it.
 */
class JobRunner(
    private val ctx: Context,
    val node: NodeRuntime,
    private val secrets: SecretStore,
    private val settings: () -> AppSettings,
    private val emit: (IdeEvent) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val ids = AtomicLong(1000)
    private val jobs = ConcurrentHashMap<Long, RunningJob>()

    init { RuntimeKeeper.stopAll = { stopAll() } }

    val runningCount get() = jobs.size

    fun stopAll() { jobs.values.forEach { it.stop() } }

    /** Environment for a process: runtime defaults, then the project's variables, then [extra]. */
    fun environment(project: Project?, node: Boolean, extra: Map<String, String> = emptyMap()): Map<String, String> {
        val s = settings()
        val base = LinkedHashMap<String, String>()
        if (node) base += this.node.baseEnv(s.npmRegistry, s.npmRunScripts)
        else base += mapOf("HOME" to this.node.home.absolutePath, "TMPDIR" to ctx.cacheDir.absolutePath, "PATH" to "/system/bin:/system/xbin", "LANG" to "en_US.UTF-8")
        if (project != null) secrets.env(project.id).forEach { if (it.key.isNotBlank()) base[it.key] = it.value }
        base += extra
        return base
    }

    private fun begin(kind: JobKind, label: String, script: String?, lang: Language?): Pair<Long, Long> {
        val id = ids.incrementAndGet()
        val s = settings()
        RuntimeKeeper.begin(ctx, id, label, s.foregroundService, s.wakeLock)
        emit(IdeEvent.JobStarted(id.toString(), kind, script, lang))
        return id to System.currentTimeMillis()
    }

    private fun finishLog(log: LogBuffer, info: ExitInfo, startedAt: Long) {
        val secs = (System.currentTimeMillis() - startedAt) / 1000.0
        when {
            info.stopped -> log.line(LineKind.Info, "[stopped]")
            info.code == 0 -> log.line(LineKind.Success, "[exit 0 · ${"%.1f".format(secs)}s]")
            info.code == null -> log.line(LineKind.Err, "[process ended without an exit code]")
            else -> log.line(LineKind.Err, "[exit ${info.code}]")
        }
        log.flushPartial()
    }

    private fun listener(log: LogBuffer, onExit: (ExitInfo) -> Unit) = object : NodeJobListener {
        override fun onOutput(stderr: Boolean, text: String) = log.write(if (stderr) LineKind.Err else LineKind.Out, text)
        override fun onExit(info: ExitInfo) { main.post { onExit(info) } }
    }

    /** Runs `node args` (args already include the script). */
    fun runNode(kind: JobKind, project: Project?, cwd: File, args: List<String>, log: LogBuffer, label: String, script: String?, lang: Language?,
                extraEnv: Map<String, String> = emptyMap(), onDone: (ExitInfo) -> Unit = {}): RunningJob? {
        val (id, t0) = begin(kind, label, script, lang)
        var handle: NodeJobHandle? = null
        val job = RunningJob(id, kind) { handle?.stop() }
        jobs[id] = job
        val l = listener(log) { info ->
            jobs.remove(id); RuntimeKeeper.end(ctx, id); finishLog(log, info, t0)
            emit(IdeEvent.JobFinished(id.toString(), info.ok, info.stopped))
            onDone(info)
        }
        handle = node.start(args, cwd, environment(project, true, extraEnv), l)
        if (handle == null) return null  // listener already received the failure and cleaned up
        if (job.stopRequested) handle.stop()
        return job
    }

    /** Runs the bundled npm or npx (`tool` is "npm" or "npx"). */
    fun runNpm(tool: String, kind: JobKind, project: Project?, cwd: File, args: List<String>, log: LogBuffer, label: String, onDone: (ExitInfo) -> Unit = {}): RunningJob? {
        node.runCatching { prepare() }
        val cli = if (tool == "npx") node.npxCli else node.npmCli
        if (!cli.exists()) {
            log.line(LineKind.Err, "npm is not bundled in this build. Run scripts/fetch-node-runtime.sh and rebuild (see README).")
            main.post { onDone(ExitInfo(127, false)) }
            return null
        }
        return runNode(kind, project, cwd, listOf(cli.absolutePath) + args, log, label, null, null, onDone = onDone)
    }

    fun runShell(project: Project?, cwd: File, line: String, log: LogBuffer, onDone: (ExitInfo) -> Unit = {}): RunningJob? {
        val (id, t0) = begin(JobKind.Command, "Running a command", null, null)
        var handle: ShellHandle? = null
        val job = RunningJob(id, JobKind.Command) { handle?.stop() }
        jobs[id] = job
        handle = ShellRunner.start(line, cwd, environment(project, false), listener(log) { info ->
            jobs.remove(id); RuntimeKeeper.end(ctx, id); finishLog(log, info, t0)
            emit(IdeEvent.JobFinished(id.toString(), info.ok, info.stopped)); onDone(info)
        })
        if (handle == null) return null
        if (job.stopRequested) handle.stop()
        return job
    }
}
