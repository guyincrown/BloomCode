package com.bloomcode.ide.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A local profile. Works without any sign-in; signing in with Google only adds cloud backup. */
data class Profile(
    val id: String,
    val name: String = "Me",
    val emoji: String = "",
    val colorIndex: Int = 0,
    val bio: String = "",
    val discord: String = "",
    val defaultBranch: String = "main",
    /** Google account this profile's backups belong to (empty = local only). Not a secret. */
    val googleEmail: String = "",
    /** 0 = no custom photo; changes every time the photo is replaced so the UI reloads it. */
    val photoVersion: Long = 0,
) {
    val initial: String get() = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    fun toJson() = JSONObject().put("id", id).put("name", name).put("emoji", emoji).put("color", colorIndex).put("bio", bio)
        .put("discord", discord).put("defaultBranch", defaultBranch).put("googleEmail", googleEmail).put("photoVersion", photoVersion)

    companion object {
        const val DEFAULT_ID = "default"
        fun fromJson(o: JSONObject) = Profile(
            id = o.getString("id"), name = o.optString("name", "Me").ifBlank { "Me" }, emoji = o.optString("emoji"),
            colorIndex = o.optInt("color"), bio = o.optString("bio"), discord = o.optString("discord"),
            defaultBranch = o.optString("defaultBranch", "main").ifBlank { "main" }, googleEmail = o.optString("googleEmail"), photoVersion = o.optLong("photoVersion"),
        )
    }
}

/**
 * All profiles plus which one is active. The first profile ("default") keeps using the pre-profile storage files, so
 * existing installs lose nothing. Every other profile gets its own settings file, secrets file and hub preferences.
 */
class ProfileStore(private val ctx: Context) {
    private val file = File(ctx.filesDir, "profiles.json")
    private val _profiles = MutableStateFlow<List<Profile>>(emptyList())
    private val _active = MutableStateFlow(Profile.DEFAULT_ID)
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()
    val activeId: StateFlow<String> = _active.asStateFlow()
    /** True when no profile file existed: a fresh install (or one after uninstall). Drives the welcome sheet. */
    val firstRun: Boolean

    init {
        var fresh = true
        try {
            if (file.exists()) {
                val o = JSONObject(file.readText())
                val arr = o.getJSONArray("profiles")
                _profiles.value = (0 until arr.length()).map { Profile.fromJson(arr.getJSONObject(it)) }
                _active.value = o.optString("active", Profile.DEFAULT_ID)
                fresh = false
            }
        } catch (_: Exception) {}
        // An install from before profiles already has settings: not a "first run".
        if (fresh && File(ctx.filesDir, "datastore/bloomcode_settings.preferences_pb").exists()) fresh = false
        if (_profiles.value.isEmpty()) { _profiles.value = listOf(Profile(Profile.DEFAULT_ID, "Me")); _active.value = Profile.DEFAULT_ID; persist() }
        if (_profiles.value.none { it.id == _active.value }) _active.value = _profiles.value.first().id
        firstRun = fresh
    }

    val active: Profile get() = _profiles.value.firstOrNull { it.id == _active.value } ?: _profiles.value.first()
    val activeProfileId: String get() = _active.value

    @Synchronized private fun persist() {
        val o = JSONObject().put("active", _active.value).put("profiles", JSONArray().also { a -> _profiles.value.forEach { a.put(it.toJson()) } })
        val tmp = File(file.parentFile, "profiles.tmp"); tmp.writeText(o.toString())
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    fun create(name: String): Profile {
        val id = "p" + java.lang.Long.toString(System.currentTimeMillis(), 36)
        val p = Profile(id, name.trim().ifBlank { "Profile" }, colorIndex = _profiles.value.size % 8)
        _profiles.value = _profiles.value + p; persist(); return p
    }

    fun update(p: Profile) { _profiles.value = _profiles.value.map { if (it.id == p.id) p else it }; persist() }
    fun updateActive(f: (Profile) -> Profile) = update(f(active))
    fun switchTo(id: String) { if (_profiles.value.any { it.id == id }) { _active.value = id; persist() } }

    /** Removes a profile and its files. The last profile cannot be deleted. */
    fun delete(id: String): Boolean {
        if (_profiles.value.size <= 1) return false
        val wasActive = _active.value == id
        _profiles.value = _profiles.value.filter { it.id != id }
        if (wasActive) _active.value = _profiles.value.first().id
        persist()
        File(ctx.filesDir, "datastore/${settingsFileName(id)}.preferences_pb").delete()
        File(ctx.filesDir, secretsFileName(id)).delete()
        Avatars.file(ctx, id).delete()
        ctx.getSharedPreferences(hubPrefsName(id), Context.MODE_PRIVATE).edit().clear().apply()
        return true
    }

    /** Replaces everything (restore from a backup). */
    fun replaceAll(list: List<Profile>, activeId: String) {
        if (list.isEmpty()) return
        _profiles.value = list; _active.value = if (list.any { it.id == activeId }) activeId else list.first().id; persist()
    }

    companion object {
        fun settingsFileName(id: String) = if (id == Profile.DEFAULT_ID) "bloomcode_settings" else "bloomcode_settings_$id"
        fun secretsFileName(id: String) = if (id == Profile.DEFAULT_ID) "secrets.bin" else "secrets_$id.bin"
        fun hubPrefsName(id: String) = if (id == Profile.DEFAULT_ID) "bloomcode_hub" else "bloomcode_hub_$id"
        val avatarColors = listOf(0xFF7C5CFF, 0xFFE05A8A, 0xFF2FA37A, 0xFFE0903A, 0xFF3B8EDB, 0xFFB5527A, 0xFF5B6B7A, 0xFFC4A228)
    }
}
