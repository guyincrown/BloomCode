package com.bloomcode.ide.hub

import android.content.Context

/** Hub settings that are not secrets. (Moved to the per-profile store when profiles arrive.) */
class HubPrefs(private val ctx: Context, private val profileId: () -> String = { com.bloomcode.ide.data.Profile.DEFAULT_ID }) {
    private val sp get() = ctx.getSharedPreferences(com.bloomcode.ide.data.ProfileStore.hubPrefsName(profileId()), Context.MODE_PRIVATE)

    var guardEnabled: Boolean
        get() = sp.getBoolean("secret_guard", true)
        set(v) { sp.edit().putBoolean("secret_guard", v).apply() }

    var notifyActions: Boolean
        get() = sp.getBoolean("notify_actions", true)
        set(v) { sp.edit().putBoolean("notify_actions", v).apply() }
    var notifyGit: Boolean
        get() = sp.getBoolean("notify_git", true)
        set(v) { sp.edit().putBoolean("notify_git", v).apply() }
    var notifyBot: Boolean
        get() = sp.getBoolean("notify_bot", true)
        set(v) { sp.edit().putBoolean("notify_bot", v).apply() }

    /** Connected Discord bots as JSON (id, name, avatar, linked BotForge project). The tokens are in SecretStore, never here. */
    var botsJson: String
        get() = sp.getString("bots_json", "[]") ?: "[]"
        set(v) { sp.edit().putString("bots_json", v).apply() }
    var selectedBot: String
        get() = sp.getString("bot_selected", "") ?: ""
        set(v) { sp.edit().putString("bot_selected", v).apply() }

    /** Repositories whose latest Actions run is checked in the background. */
    var watched: Set<String>
        get() = HashSet(sp.getStringSet("watched", emptySet()) ?: emptySet())
        set(v) { sp.edit().putStringSet("watched", HashSet(v)).apply() }

    fun lastSeen(repo: String): String? = sp.getString("seen:$repo", null)
    fun setLastSeen(repo: String, value: String) { sp.edit().putString("seen:$repo", value).apply() }
}
