package com.bloomcode.ide.hub

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bloomcode.ide.BloomApp
import com.bloomcode.ide.core.Redactor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** A connected Discord bot. The token itself is in SecretStore under [id]. [project] is the BotForge project it is linked to ("" = none). */
data class BotConn(val id: String, val name: String, val avatar: String?, val project: String = "")

enum class LiveState { Checking, Live, BadToken, Offline, Limited, Error }

class BotLive(val state: LiveState, val ping: Int?, val authMs: Int?, val info: DiscordBotInfo?, val message: String?, val at: Long)

class BotViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as BloomApp).container

    var conns by mutableStateOf(readConns()); private set
    var selected by mutableStateOf(c.hubPrefs.selectedBot.takeIf { id -> conns.any { it.id == id } } ?: conns.firstOrNull()?.id)
        private set
    val live = mutableStateMapOf<String, BotLive>()
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

    val current: BotConn? get() = conns.firstOrNull { it.id == selected }

    private fun readConns(): List<BotConn> = try {
        val a = JSONArray(c.hubPrefs.botsJson)
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
            BotConn(it.getString("id"), it.optString("name", "bot"), it.optString("avatar").ifEmpty { null }, it.optString("project"))
        }
    } catch (e: Exception) { emptyList() }

    private fun save(list: List<BotConn>) {
        conns = list
        c.hubPrefs.botsJson = JSONArray(list.map { JSONObject().put("id", it.id).put("name", it.name).put("avatar", it.avatar ?: "").put("project", it.project) }).toString()
    }

    fun select(id: String) { selected = id; c.hubPrefs.selectedBot = id }
    fun clearError() { error = null }

    /** Checks the token with Discord, then stores it encrypted. A wrong token is never saved. */
    fun connect(raw: String, done: () -> Unit = {}) {
        val token = DiscordApi.clean(raw)
        if (!DiscordApi.looksLikeToken(token)) { error = "That does not look like a bot token. Copy it from Developer Portal > Bot > Reset Token."; return }
        busy = true; error = null
        viewModelScope.launch {
            try {
                val (id, name, avatar) = withContext(Dispatchers.IO) { DiscordApi.whoAmI(token) }
                c.secrets.setBotToken(id, token)
                Redactor.register(token)
                val existing = conns.firstOrNull { it.id == id }
                save(conns.filter { it.id != id } + BotConn(id, name, avatar, existing?.project.orEmpty()))
                select(id); done()
                refresh(id)
            } catch (e: CancellationException) { throw e
            } catch (e: DiscordException) { error = e.message
            } catch (e: Exception) { error = "Could not connect: " + Redactor.redact(e.message ?: "unknown error")
            } finally { busy = false }
        }
    }

    fun disconnect(id: String) {
        c.secrets.setBotToken(id, null)
        live.remove(id)
        val left = conns.filter { it.id != id }
        save(left)
        if (selected == id) { val next = left.firstOrNull()?.id; if (next != null) select(next) else { selected = null; c.hubPrefs.selectedBot = "" } }
    }

    fun linkProject(id: String, projectId: String) = save(conns.map { if (it.id == id) it.copy(project = projectId) else it })

    /** Fresh status + ping + info. Safe to call every few seconds from the screen; overlapping calls are dropped. */
    fun refresh(id: String?) {
        id ?: return
        val token = c.secrets.botToken(id) ?: return
        if (live[id]?.state == LiveState.Checking) return
        val before = live[id]
        live[id] = BotLive(LiveState.Checking, before?.ping, before?.authMs, before?.info, null, System.currentTimeMillis())
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val ping = try { DiscordApi.ping() } catch (e: DiscordException) { if (e.offline) throw e else null }
                    val t0 = System.nanoTime()
                    val info = DiscordApi.info(token)
                    val authMs = ((System.nanoTime() - t0) / 1_000_000).toInt()
                    BotLive(LiveState.Live, ping, authMs, info, null, System.currentTimeMillis())
                } catch (e: DiscordException) {
                    val st = when { e.badToken -> LiveState.BadToken; e.offline -> LiveState.Offline; e.code == 429 -> LiveState.Limited; else -> LiveState.Error }
                    BotLive(st, null, null, before?.info, e.message, System.currentTimeMillis())
                } catch (e: Exception) {
                    BotLive(LiveState.Error, null, null, before?.info, Redactor.redact(e.message ?: "unknown error"), System.currentTimeMillis())
                }
            }
            live[id] = result
        }
    }
}
