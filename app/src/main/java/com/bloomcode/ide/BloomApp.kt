package com.bloomcode.ide

import android.app.Application
import com.bloomcode.ide.data.AppSettings
import com.bloomcode.ide.data.ProjectRepository
import com.bloomcode.ide.data.SecretStore
import com.bloomcode.ide.data.SettingsRepository
import com.bloomcode.ide.git.GitManager
import com.bloomcode.ide.rpc.RpcManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class BloomApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Small manual dependency container; no DI framework needed at this size. */
class AppContainer(val app: Application) {
    val settingsRepo = SettingsRepository(app)
    val secrets = SecretStore(app)
    val projects = ProjectRepository(app)

    /** Latest settings, readable from any thread. Loaded once synchronously so the first frame uses the saved theme. */
    @Volatile var settings: AppSettings = runBlocking { try { settingsRepo.flow.first() } catch (e: Exception) { AppSettings() } }

    val git = GitManager({ secrets.gitToken() }, { settings.gitName to settings.gitEmail })

    init { secrets.syncRedactor(); RpcManager.updateSettings(settings.rpc) }
}
