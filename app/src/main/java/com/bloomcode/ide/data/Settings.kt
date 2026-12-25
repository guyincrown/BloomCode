package com.bloomcode.ide.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import java.io.File
import com.bloomcode.ide.rpc.RpcSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch


/** OLD is the default look; NEW is opt-in. Stored by name. */
enum class AppUiStyle { OLD, NEW }

/** Every field here is read by real code; nothing in Settings is decorative. */
data class AppSettings(
    // appearance
    val uiStyle: AppUiStyle = AppUiStyle.NEW,
    val themeMode: Int = 1,              // 0 system, 1 dark, 2 light
    val accent: Int = 0,
    val amoled: Boolean = true,         // dark theme: pure black background
    val animations: Boolean = true,
    val haptics: Boolean = true,
    val christmas: Boolean = true,
    // editor
    val editorFont: Int = 0,             // 0 system monospace, 1 serif monospace, 2 custom file
    val customFontPath: String = "",
    val fontSize: Int = 14,
    val tabSize: Int = 2,
    val useSpaces: Boolean = true,
    val lineNumbers: Boolean = true,
    val wordWrap: Boolean = false,
    val autoIndent: Boolean = true,
    val autoClose: Boolean = true,
    val autoSave: Boolean = false,
    val highlightLine: Boolean = true,
    val symbolBar: Boolean = true,
    // runtime
    val showHiddenFiles: Boolean = false,
    // git identity
    val gitName: String = "",
    val gitEmail: String = "",
    // rich presence
    val rpc: RpcSettings = RpcSettings(),
) {
    val indentUnit: String get() = if (useSpaces) " ".repeat(tabSize) else "\t"
}

object Keys {
    val uiStyle = stringPreferencesKey("ui_style")
    val themeMode = intPreferencesKey("theme_mode")
    val accent = intPreferencesKey("accent")
    val amoled = booleanPreferencesKey("amoled")
    val animations = booleanPreferencesKey("animations")
    val haptics = booleanPreferencesKey("haptics")
    val christmas = booleanPreferencesKey("christmas")
    val editorFont = intPreferencesKey("editor_font")
    val customFontPath = stringPreferencesKey("custom_font_path")
    val fontSize = intPreferencesKey("font_size")
    val tabSize = intPreferencesKey("tab_size")
    val useSpaces = booleanPreferencesKey("use_spaces")
    val lineNumbers = booleanPreferencesKey("line_numbers")
    val wordWrap = booleanPreferencesKey("word_wrap")
    val autoIndent = booleanPreferencesKey("auto_indent")
    val autoClose = booleanPreferencesKey("auto_close")
    val autoSave = booleanPreferencesKey("auto_save")
    val highlightLine = booleanPreferencesKey("highlight_line")
    val symbolBar = booleanPreferencesKey("symbol_bar")
    val showHiddenFiles = booleanPreferencesKey("show_hidden")
    val gitName = stringPreferencesKey("git_name")
    val gitEmail = stringPreferencesKey("git_email")
    // rpc
    val rpcEnabled = booleanPreferencesKey("rpc_enabled")
    val rpcPrivate = booleanPreferencesKey("rpc_private")
    val rpcProject = booleanPreferencesKey("rpc_project")
    val rpcFile = booleanPreferencesKey("rpc_file")
    val rpcLanguage = booleanPreferencesKey("rpc_language")
    val rpcElapsed = booleanPreferencesKey("rpc_elapsed")
    val rpcEditing = booleanPreferencesKey("rpc_editing")
    val rpcTerminal = booleanPreferencesKey("rpc_terminal")
    val rpcBot = booleanPreferencesKey("rpc_bot")
    val rpcGit = booleanPreferencesKey("rpc_git")
    val rpcBuild = booleanPreferencesKey("rpc_build")
    val rpcProfile = booleanPreferencesKey("rpc_profile")
    val rpcKeepIdle = booleanPreferencesKey("rpc_keep_idle")
}

/** Settings are stored per profile: one DataStore file each (the first profile keeps the original file name). */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepository(private val context: Context, private val profiles: ProfileStore) {
    private val stores = HashMap<String, DataStore<Preferences>>()
    private val writerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Synchronized fun storeFor(id: String): DataStore<Preferences> = stores.getOrPut(id) {
        PreferenceDataStoreFactory.create(scope = writerScope) { File(context.filesDir, "datastore/${ProfileStore.settingsFileName(id)}.preferences_pb").apply { parentFile?.mkdirs() } }
    }
    private val store: DataStore<Preferences> get() = storeFor(profiles.activeProfileId)

    /** Preferences of one profile as plain JSON values, for backups and profile export. */
    suspend fun exportJson(id: String): org.json.JSONObject {
        val o = org.json.JSONObject()
        for ((k, v) in storeFor(id).data.first().asMap()) {
            val t = when (v) { is Boolean -> "b"; is Int -> "i"; is String -> "s"; is Long -> "l"; is Float -> "f"; is Double -> "d"; else -> continue }
            o.put(k.name, org.json.JSONObject().put("t", t).put("v", v))
        }
        return o
    }

    suspend fun importJson(id: String, o: org.json.JSONObject) {
        storeFor(id).edit { p ->
            p.clear()
            for (name in o.keys()) {
                val e = o.optJSONObject(name) ?: continue
                when (e.optString("t")) {
                    "b" -> p[booleanPreferencesKey(name)] = e.getBoolean("v")
                    "i" -> p[intPreferencesKey(name)] = e.getInt("v")
                    "s" -> p[stringPreferencesKey(name)] = e.getString("v")
                    "l" -> p[longPreferencesKey(name)] = e.getLong("v")
                }
            }
        }
    }

    val flow: Flow<AppSettings> = profiles.activeId.flatMapLatest { id -> storeFor(id).data }.map { p ->
        val d = AppSettings(); val r = RpcSettings()
        AppSettings(
            uiStyle = AppUiStyle.entries.firstOrNull { it.name == p[Keys.uiStyle] } ?: d.uiStyle,
            themeMode = p[Keys.themeMode] ?: d.themeMode,
            accent = p[Keys.accent] ?: d.accent,
            amoled = p[Keys.amoled] ?: d.amoled,
            animations = p[Keys.animations] ?: d.animations,
            haptics = p[Keys.haptics] ?: d.haptics,
            christmas = p[Keys.christmas] ?: d.christmas,
            editorFont = p[Keys.editorFont] ?: d.editorFont,
            customFontPath = p[Keys.customFontPath] ?: d.customFontPath,
            fontSize = (p[Keys.fontSize] ?: d.fontSize).coerceIn(10, 28),
            tabSize = (p[Keys.tabSize] ?: d.tabSize).coerceIn(2, 8),
            useSpaces = p[Keys.useSpaces] ?: d.useSpaces,
            lineNumbers = p[Keys.lineNumbers] ?: d.lineNumbers,
            wordWrap = p[Keys.wordWrap] ?: d.wordWrap,
            autoIndent = p[Keys.autoIndent] ?: d.autoIndent,
            autoClose = p[Keys.autoClose] ?: d.autoClose,
            autoSave = p[Keys.autoSave] ?: d.autoSave,
            highlightLine = p[Keys.highlightLine] ?: d.highlightLine,
            symbolBar = p[Keys.symbolBar] ?: d.symbolBar,
            showHiddenFiles = p[Keys.showHiddenFiles] ?: d.showHiddenFiles,
            gitName = p[Keys.gitName] ?: "",
            gitEmail = p[Keys.gitEmail] ?: "",
            rpc = RpcSettings(
                enabled = p[Keys.rpcEnabled] ?: r.enabled,
                privateMode = p[Keys.rpcPrivate] ?: r.privateMode,
                showProject = p[Keys.rpcProject] ?: r.showProject,
                showFile = p[Keys.rpcFile] ?: r.showFile,
                showLanguage = p[Keys.rpcLanguage] ?: r.showLanguage,
                showElapsed = p[Keys.rpcElapsed] ?: r.showElapsed,
                shareEditing = p[Keys.rpcEditing] ?: r.shareEditing,
                shareTerminal = p[Keys.rpcTerminal] ?: r.shareTerminal,
                shareBot = p[Keys.rpcBot] ?: r.shareBot,
                shareGit = p[Keys.rpcGit] ?: r.shareGit,
                shareBuild = p[Keys.rpcBuild] ?: r.shareBuild,
                shareProfile = p[Keys.rpcProfile] ?: r.shareProfile,
                keepIdleInBackground = p[Keys.rpcKeepIdle] ?: r.keepIdleInBackground,
            ),
        )
    }

    private val writer = writerScope

    suspend fun <T> set(key: Preferences.Key<T>, value: T) { store.edit { it[key] = value } }

    /** Fire-and-forget write that survives the caller's scope being cancelled. */
    fun <T> save(key: Preferences.Key<T>, value: T) { writer.launch { try { set(key, value) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("BloomSettings", "Could not save setting ${key.name}", e) } } }
}
