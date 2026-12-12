package com.bloomcode.ide.runtime

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bloomcode.ide.data.Project
import com.bloomcode.ide.data.SecretStore
import com.bloomcode.ide.editor.Language
import com.bloomcode.ide.rpc.BotAction
import com.bloomcode.ide.rpc.IdeEvent
import com.bloomcode.ide.rpc.JobKind
import org.json.JSONObject
import java.io.File

enum class BotState { Stopped, Installing, Running, Crashed }

/** Install / run / stop / restart / debug a Discord.js bot for one project. Output goes to [log], redacted. */
class BotController(
    val project: Project,
    private val dir: File,
    private val runner: JobRunner,
    private val secrets: SecretStore,
    private val emit: (IdeEvent) -> Unit,
) {
    val log = LogBuffer()
    var state by mutableStateOf(BotState.Stopped)
        private set
    var startedAt by mutableStateOf(0L)
        private set
    var autoRestart by mutableStateOf(false)
    var debug by mutableStateOf(false)
        private set
    var restarts by mutableIntStateOf(0)
        private set
    var lastExit by mutableStateOf<Int?>(null)
        private set

    private var job: RunningJob? = null
    private var stopping = false
    private val main = Handler(Looper.getMainLooper())
    private var restartRunnable: Runnable? = null
    private var crashStreak = 0

    val installed: Boolean get() = File(dir, "node_modules/discord.js/package.json").exists()
    val hasPackageJson: Boolean get() = File(dir, "package.json").exists()

    fun entry(): String = try { JSONObject(File(dir, "package.json").readText()).optString("main").ifEmpty { "index.js" } } catch (e: Exception) { "index.js" }

    /** Names of the variables that make the bot work and are currently missing. */
    fun missingConfig(): List<String> {
        val have = secrets.env(project.id).filter { it.value.isNotBlank() }.map { it.key }.toSet()
        return listOf("DISCORD_TOKEN").filter { it !in have }
    }

    fun install() {
        if (state == BotState.Installing || state == BotState.Running) return
        state = BotState.Installing
        log.line(LineKind.Info, "$ npm install discord.js")
        job = runner.runNpm("npm", JobKind.BotInstall, project, dir, listOf("install", "discord.js"), log, "Installing discord.js") { info ->
            state = BotState.Stopped; job = null
            if (info.ok) log.line(LineKind.Success, "discord.js installed.")
        }
        if (job == null) state = BotState.Stopped
    }

    fun start(): String? {
        if (state == BotState.Running || state == BotState.Installing) return null
        if (!File(dir, entry()).exists()) return "Entry file ${entry()} not found"
        if (!installed) return "discord.js is not installed. Use Install discord.js first."
        val missing = missingConfig()
        if (missing.isNotEmpty()) return "Missing configuration: ${missing.joinToString()}. Open Configure."
        stopping = false
        launch()
        return null
    }

    private fun launch() {
        cancelRestart()
        log.line(LineKind.Info, "$ node ${entry()}${if (debug) "   (debug mode)" else ""}")
        val extra = if (debug) mapOf("NODE_ENV" to "development", "NODE_OPTIONS" to "--trace-warnings --trace-uncaught") else emptyMap()
        state = BotState.Running; startedAt = System.currentTimeMillis(); lastExit = null
        val t0 = startedAt
        job = runner.runNode(JobKind.BotRun, project, dir, listOf(entry()), log, "Discord bot running · ${project.name}", entry(), Language.JAVASCRIPT, extra) { info ->
            job = null
            lastExit = info.code
            val ranFor = System.currentTimeMillis() - t0
            if (stopping || info.stopped) { state = BotState.Stopped; return@runNode }
            if (info.ok) { state = BotState.Stopped; return@runNode }
            state = BotState.Crashed
            crashStreak = if (ranFor > 60_000) 1 else crashStreak + 1
            if (autoRestart && crashStreak <= 5) {
                val delay = (2000L shl (crashStreak - 1)).coerceAtMost(30_000L)
                log.line(LineKind.Info, "Auto-restart in ${delay / 1000}s (attempt $crashStreak of 5)…")
                restarts++
                val r = Runnable { restartRunnable = null; if (!stopping) launch() }
                restartRunnable = r; main.postDelayed(r, delay)
            }
        }
        if (job == null) state = BotState.Crashed
    }

    private fun cancelRestart() { restartRunnable?.let { main.removeCallbacks(it) }; restartRunnable = null }

    fun stop() {
        stopping = true
        cancelRestart()
        if (job == null && state == BotState.Crashed) { state = BotState.Stopped; return }
        job?.stop()
    }

    fun restart(): String? {
        emit(IdeEvent.Bot(BotAction.Restarted))
        if (state == BotState.Running) {
            val j = job
            stopping = true; cancelRestart()
            j?.stop()
            // wait for the process to end, then start again
            val r = object : Runnable { var tries = 0; override fun run() { if (job == null || tries++ > 50) { stopping = false; start()?.let { log.line(LineKind.Err, it) } } else main.postDelayed(this, 100) } }
            main.postDelayed(r, 100)
            return null
        }
        return start()
    }

    fun updateDebug(on: Boolean) {
        if (debug == on) return
        debug = on
        emit(IdeEvent.Bot(if (on) BotAction.DebugOn else BotAction.DebugOff))
        if (state == BotState.Running) log.line(LineKind.Info, "Debug mode ${if (on) "on" else "off"} takes effect on the next start.")
    }

    fun onConfigured() = emit(IdeEvent.Bot(BotAction.Configured))
}
