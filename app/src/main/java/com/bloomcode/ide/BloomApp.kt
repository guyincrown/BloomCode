package com.bloomcode.ide

import android.app.Application
import com.bloomcode.ide.data.AppSettings
import com.bloomcode.ide.data.ProjectRepository
import com.bloomcode.ide.data.Project
import com.bloomcode.ide.data.SecretStore
import com.bloomcode.ide.data.SettingsRepository
import com.bloomcode.ide.git.GitManager
import com.bloomcode.ide.rpc.RpcManager
import com.bloomcode.ide.runtime.BotController
import com.bloomcode.ide.runtime.JobRunner
import com.bloomcode.ide.runtime.NodeRuntime
import com.bloomcode.ide.runtime.TerminalSession
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File

class BloomApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Node.js host processes (":nodeN") also create an Application; they must not initialise the IDE.
        if (!isMainProcess()) return
        container = AppContainer(this)
    }

    private fun isMainProcess(): Boolean = try {
        File("/proc/self/cmdline").readText().trim('\u0000') == packageName
    } catch (e: Exception) { true }
}

/** Small manual dependency container; no DI framework needed at this size. */
class AppContainer(val app: Application) {
    val settingsRepo = SettingsRepository(app)
    val secrets = SecretStore(app)
    val projects = ProjectRepository(app)
    val node = NodeRuntime(app)

    /** Latest settings, readable from any thread. Loaded once synchronously so the first frame uses the saved theme. */
    @Volatile var settings: AppSettings = runBlocking { try { settingsRepo.flow.first() } catch (e: Exception) { AppSettings() } }

    val runner = JobRunner(app, node, secrets, { settings }, RpcManager::post)
    val git = GitManager({ secrets.gitToken() }, { settings.gitName to settings.gitEmail })

    private val terminals = HashMap<String, TerminalSession>()
    private val bots = HashMap<String, BotController>()

    init { secrets.syncRedactor(); RpcManager.updateSettings(settings.rpc) }

    @Synchronized fun terminal(p: Project): TerminalSession = terminals.getOrPut(p.id) { TerminalSession(p, projects.dir(p), runner, secrets, RpcManager::post) }
    @Synchronized fun bot(p: Project): BotController = bots.getOrPut(p.id) { BotController(p, projects.dir(p), runner, secrets, RpcManager::post) }
    @Synchronized fun forget(p: Project) { terminals.remove(p.id)?.stop(); bots.remove(p.id)?.stop() }
}
