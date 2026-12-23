package com.bloomcode.ide.hub

import com.bloomcode.ide.core.Redactor
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

class DiscordGuild(val id: String, val name: String, val members: Int, val iconUrl: String?)

/** Everything the Bot page shows about a connected bot. Built from three read-only REST calls; nothing here changes the bot. */
class DiscordBotInfo(
    val id: String, val name: String, val avatarUrl: String?, val verified: Boolean,
    val appName: String, val description: String, val publicBot: Boolean, val codeGrant: Boolean, val ownerName: String,
    val flags: Long, val guildCount: Int, val guilds: List<DiscordGuild>, val commandCount: Int,
) {
    private fun has(bit: Int) = flags and (1L shl bit) != 0L
    /** Privileged intents as set in the Developer Portal (the "limited" bits mean the bot is not yet verified but has them on). */
    val presenceIntent get() = has(12) || has(13)
    val membersIntent get() = has(14) || has(15)
    val messageContentIntent get() = has(18) || has(19)
}

/** A failure with text that is safe to show. [code] is the HTTP status, or -1 for network trouble. */
class DiscordException(message: String, val code: Int = -1) : Exception(message) {
    val badToken get() = code == 401
    val offline get() = code == -2
}

/**
 * Minimal Discord REST client (HttpURLConnection, no extra library). Call only from a background thread.
 *
 * What it can and cannot tell you: Discord reports whether the TOKEN works and how fast Discord answers this phone.
 * Discord does not tell other apps whether a bot's program is running on its host, so "Live" here means "token valid and Discord reachable".
 */
object DiscordApi {
    private const val BASE = "https://discord.com/api/v10"
    private val tokenShape = Regex("[A-Za-z0-9_-]{20,}\\.[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]{20,}")

    class Reply(val code: Int, val body: String, val ms: Long)

    fun looksLikeToken(t: String) = tokenShape.matches(t.trim().removePrefix("Bot ").trim())
    fun clean(t: String) = t.trim().removePrefix("Bot ").trim().trim('"', '\'')

    private fun get(path: String, token: String?): Reply {
        var conn: HttpURLConnection? = null
        val start = System.nanoTime()
        try {
            conn = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 20_000
                setRequestProperty("Accept", "application/json")
                // Discord asks bots to send a User-Agent in this shape.
                setRequestProperty("User-Agent", "DiscordBot (https://github.com/guyincrown/BloomCode, 1.0)")
                if (token != null) setRequestProperty("Authorization", "Bot $token")
            }
            val code = conn.responseCode
            val body = (if (code >= 400) conn.errorStream else conn.inputStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return Reply(code, body, (System.nanoTime() - start) / 1_000_000)
        } catch (e: UnknownHostException) { throw DiscordException("No internet connection.", -2)
        } catch (e: ConnectException) { throw DiscordException("No internet connection.", -2)
        } catch (e: SocketTimeoutException) { throw DiscordException("Discord took too long to answer.")
        } catch (e: IOException) { throw DiscordException("Network problem: " + Redactor.redact(e.message ?: "unknown error"))
        } finally { conn?.disconnect() }
    }

    private fun check(r: Reply): Reply {
        if (r.code in 200..299) return r
        throw when (r.code) {
            401 -> DiscordException("Discord rejected this token. It was reset or is wrong.", 401)
            403 -> DiscordException("Discord refused this request (HTTP 403).", 403)
            429 -> DiscordException("Discord is rate limiting this bot. Try again in a minute.", 429)
            else -> DiscordException("Discord answered HTTP ${r.code}.", r.code)
        }
    }

    /** Round trip to Discord's edge, no login needed. Median of three so one slow packet does not scare anyone. */
    fun ping(): Int {
        val times = ArrayList<Long>()
        repeat(3) { times += get("/gateway", null).ms }
        times.sort()
        return times[1].toInt()
    }

    /** Validates the token and returns the bot's id and name. Throws [DiscordException] with a friendly message when it is wrong. */
    fun whoAmI(token: String): Triple<String, String, String?> {
        val me = JSONObject(check(get("/users/@me", token)).body)
        if (!me.optBoolean("bot", false)) throw DiscordException("That token belongs to a user account, not a bot. Use the bot token from the Developer Portal.")
        val id = me.getString("id")
        val avatar = me.optString("avatar").takeIf { it.isNotEmpty() && it != "null" }
        return Triple(id, me.optString("username", "bot"), avatar?.let { "https://cdn.discordapp.com/avatars/$id/$it.png?size=128" })
    }

    fun info(token: String): DiscordBotInfo {
        val me = JSONObject(check(get("/users/@me", token)).body)
        val id = me.getString("id")
        val avatar = me.optString("avatar").takeIf { it.isNotEmpty() && it != "null" }

        // Application details are nice to have; a failure here must not hide the rest.
        var appName = me.optString("username"); var desc = ""; var public = false; var grant = false; var owner = ""; var flags = 0L
        try {
            val app = JSONObject(check(get("/applications/@me", token)).body)
            appName = app.optString("name", appName); desc = app.optString("description"); public = app.optBoolean("bot_public"); grant = app.optBoolean("bot_require_code_grant")
            flags = app.optLong("flags", 0)
            owner = app.optJSONObject("team")?.optString("name").orEmpty().ifEmpty { app.optJSONObject("owner")?.optString("username").orEmpty() }
        } catch (e: DiscordException) { if (e.badToken || e.offline) throw e }

        val guilds = ArrayList<DiscordGuild>()
        try {
            val arr = JSONArray(check(get("/users/@me/guilds?with_counts=true&limit=200", token)).body)
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                val gid = g.getString("id"); val icon = g.optString("icon").takeIf { it.isNotEmpty() && it != "null" }
                guilds += DiscordGuild(gid, g.optString("name"), g.optInt("approximate_member_count", 0), icon?.let { "https://cdn.discordapp.com/icons/$gid/$it.png?size=64" })
            }
        } catch (e: DiscordException) { if (e.badToken || e.offline) throw e }

        var commands = 0
        try { commands = JSONArray(check(get("/applications/$id/commands", token)).body).length() } catch (e: DiscordException) { if (e.badToken || e.offline) throw e }

        return DiscordBotInfo(
            id, me.optString("username", "bot"), avatar?.let { "https://cdn.discordapp.com/avatars/$id/$it.png?size=128" }, me.optBoolean("verified"),
            appName, desc, public, grant, owner, flags, guilds.size, guilds.sortedByDescending { it.members }, commands,
        )
    }

    /** Name and icon URL of a server the bot is in; null when this bot can't see it. */
    fun server(token: String, guildId: String): Pair<String, String?>? = runCatching {
        val g = JSONObject(check(get("/guilds/$guildId", token)).body)
        val icon = g.optString("icon").takeIf { it.isNotEmpty() && it != "null" }
        g.getString("name") to icon?.let { "https://cdn.discordapp.com/icons/$guildId/$it.png?size=64" }
    }.getOrNull()

    /** Invite link. permissions: 0 = none, 8 = Administrator, or a custom bit field. */
    fun inviteUrl(clientId: String, permissions: Long) =
        "https://discord.com/oauth2/authorize?client_id=$clientId&scope=bot%20applications.commands&permissions=$permissions"

    /** Kick, ban, manage channels and roles, manage messages, moderate members, view/send/embed/read history/add reactions. */
    const val MODERATION_PERMISSIONS = 1099511627776L + 268435456L + 16L + 8192L + 4L + 2L + 1024L + 2048L + 16384L + 65536L + 64L
}
