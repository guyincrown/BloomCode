package com.bloomcode.ide.hub

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bloomcode.ide.BloomApp
import com.bloomcode.ide.BuildConfig
import com.bloomcode.ide.rpc.HubAction
import com.bloomcode.ide.rpc.IdeEvent
import com.bloomcode.ide.rpc.RpcManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** State of the Hub tab: GitHub account now, repos / actions / bot state in the next steps. */
class HubViewModel(app: Application) : AndroidViewModel(app) {
    private val secrets = (app as BloomApp).container.secrets

    var loggedIn by mutableStateOf(secrets.gitToken() != null); private set
    var login by mutableStateOf(secrets.githubLogin()); private set
    var device by mutableStateOf<DeviceCode?>(null); private set
    var polling by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

    private var job: Job? = null

    fun startLogin() {
        if (BuildConfig.GITHUB_CLIENT_ID.isBlank()) { error = "This build has no GitHub client id. Use a personal access token instead."; return }
        job?.cancel()
        error = null; polling = true
        job = viewModelScope.launch {
            try {
                val dc = withContext(Dispatchers.IO) { GitHubAuth.requestCode() }
                device = dc
                val token = GitHubAuth.awaitToken(dc)
                val name = withContext(Dispatchers.IO) { GitHubAuth.fetchLogin(token) }
                store(token, name)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { error = GhHttp.friendly(e)
            } finally { polling = false; device = null }
        }
    }

    fun cancelLogin() { job?.cancel(); polling = false; device = null }

    /** Fallback sign-in with a personal access token. The token is checked against GitHub before it is saved. */
    fun signInWithToken(raw: String) {
        val token = raw.trim()
        if (token.isEmpty()) { error = "Paste a token first."; return }
        error = null; busy = true
        viewModelScope.launch {
            try {
                val name = withContext(Dispatchers.IO) { GitHubAuth.fetchLogin(token) }
                store(token, name)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = GhHttp.friendly(e)
            } finally { busy = false }
        }
    }

    /** Re-reads the GitHub login after the active profile changed. */
    fun reloadAccount() { cancelLogin(); loggedIn = secrets.gitToken() != null; login = secrets.githubLogin(); error = null; refreshProfile() }

    fun signOut() { cancelLogin(); secrets.setGitToken(null); secrets.syncRedactor(); loggedIn = false; login = null; RpcManager.post(IdeEvent.Hub(HubAction.SignedOut)) }

    /** A token saved earlier (Git screen) without a login name: look the name up once. */
    fun refreshProfile() {
        val token = secrets.gitToken()
        // The token can be changed or removed on the Git screen: the Hub always follows what is stored.
        loggedIn = token != null
        if (token == null) { login = null; return }
        login = secrets.githubLogin()
        val recheck = GhHttp.tokenRejected
        if (login != null && !recheck) return
        GhHttp.tokenRejected = false
        viewModelScope.launch {
            try {
                val name = withContext(Dispatchers.IO) { GitHubAuth.fetchLogin(token) }
                secrets.setGithubLogin(name); login = name
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                if ((e as? GhException)?.code == 401) {
                    // GitHub really rejects this token: sign out so the sign-in screen comes back instead of errors everywhere.
                    GhHttp.tokenRejected = false
                    secrets.setGitToken(null); secrets.syncRedactor()
                    loggedIn = false; login = null
                    error = "GitHub no longer accepts the saved token. Sign in again."
                }
            }
        }
    }

    private fun store(token: String, name: String) {
        secrets.setGitToken(token); secrets.setGithubLogin(name); secrets.syncRedactor()
        loggedIn = true; login = name; error = null
        RpcManager.post(IdeEvent.Hub(HubAction.SignedIn))
    }
}
