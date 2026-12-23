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
        com.bloomcode.ide.forge.ForgeBridge.init(this, container.projects, container.secrets)
        com.bloomcode.ide.hub.HubNotifier.ensureChannels(this)
        com.bloomcode.ide.hub.HubWork.sync(this, container.hubPrefs)
    }
}

/** Small manual dependency container; no DI framework needed at this size. */
class AppContainer(val app: Application) {
    val profiles = com.bloomcode.ide.data.ProfileStore(app)
    val backupPrefs = com.bloomcode.ide.data.BackupPrefs(app)
    val settingsRepo = SettingsRepository(app, profiles)
    val secrets = SecretStore(app) { profiles.activeProfileId }
    val projects = ProjectRepository(app)
    val hubPrefs = com.bloomcode.ide.hub.HubPrefs(app) { profiles.activeProfileId }
    val remoteDrafts = com.bloomcode.ide.hub.RemoteDrafts(app)
    val offlineQueue = com.bloomcode.ide.hub.OfflineQueue(app)

    /** Latest settings, readable from any thread. Loaded once synchronously so the first frame uses the saved theme. */
    @Volatile var settings: AppSettings = runBlocking { try { settingsRepo.flow.first() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { AppSettings() } }

    val git = GitManager({ secrets.gitToken() }, { commitIdentity() }, { hubPrefs.guardEnabled })

    @Volatile private var accountIdentity: Pair<String, Pair<String, String>>? = null

    /** What the user typed wins; anything left empty comes from their GitHub account. Called on background threads. */
    private fun commitIdentity(): Pair<String, String> {
        val name = settings.gitName; val email = settings.gitEmail
        if (name.isNotBlank() && email.isNotBlank()) return name to email
        val token = secrets.gitToken() ?: return name to email
        val account = accountIdentity?.takeIf { it.first == token }?.second
            ?: runCatching { com.bloomcode.ide.hub.GitHubAuth.fetchIdentity(token) }.getOrNull()?.also { accountIdentity = token to it }
            // Offline: fall back to the saved login.
            ?: secrets.githubLogin()?.let { it to "$it@users.noreply.github.com" }
            ?: return name to email
        return name.ifBlank { account.first } to email.ifBlank { account.second }
    }

    init {
        secrets.syncRedactor(); RpcManager.updateSettings(settings.rpc)
        git.defaultBranch = { profiles.active.defaultBranch }
        git.onPushed = { dir -> com.bloomcode.ide.hub.ActionsTracker.followLocal(app, git, dir) }
        git.onPushRejected = { msg -> com.bloomcode.ide.hub.HubNotifier.git(app, "Push rejected", msg, "push-rejected", "git") }
        git.onBlocked = { files -> com.bloomcode.ide.hub.HubNotifier.git(app, "Commit blocked", "Possible secrets in: " + files.take(3).joinToString(", ") + (if (files.size > 3) " and ${files.size - 3} more" else ""), "commit-blocked", "git") }
    }
}
