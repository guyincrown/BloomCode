package com.bloomcode.ide.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.bloomcode.ide.rpc.RpcSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("bloomcode_settings")

/** Every field here is read by real code; nothing in Settings is decorative. */
data class AppSettings(
    // appearance
    val themeMode: Int = 1,              // 0 system, 1 dark, 2 light
    val accent: Int = 0,
    val animations: Boolean = true,
    val haptics: Boolean = true,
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
    val npmRegistry: String = "https://registry.npmjs.org/",
    val npmRunScripts: Boolean = false,
    val foregroundService: Boolean = true,
    val wakeLock: Boolean = false,
    val showHiddenFiles: Boolean = false,
    val terminalFontSize: Int = 12,
    // git identity
    val gitName: String = "",
    val gitEmail: String = "",
    // rich presence
    val rpc: RpcSettings = RpcSettings(),
) {
    val indentUnit: String get() = if (useSpaces) " ".repeat(tabSize) else "\t"
}

object Keys {
    val themeMode = intPreferencesKey("theme_mode")
    val accent = intPreferencesKey("accent")
    val animations = booleanPreferencesKey("animations")
    val haptics = booleanPreferencesKey("haptics")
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
    val npmRegistry = stringPreferencesKey("npm_registry")
    val npmRunScripts = booleanPreferencesKey("npm_scripts")
    val foregroundService = booleanPreferencesKey("fg_service")
    val wakeLock = booleanPreferencesKey("wake_lock")
    val showHiddenFiles = booleanPreferencesKey("show_hidden")
    val terminalFontSize = intPreferencesKey("terminal_font_size")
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
}

class SettingsRepository(private val context: Context) {
    val flow: Flow<AppSettings> = context.store.data.map { p ->
        val d = AppSettings(); val r = RpcSettings()
        AppSettings(
            themeMode = p[Keys.themeMode] ?: d.themeMode,
            accent = p[Keys.accent] ?: d.accent,
            animations = p[Keys.animations] ?: d.animations,
            haptics = p[Keys.haptics] ?: d.haptics,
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
            npmRegistry = p[Keys.npmRegistry] ?: d.npmRegistry,
            npmRunScripts = p[Keys.npmRunScripts] ?: d.npmRunScripts,
            foregroundService = p[Keys.foregroundService] ?: d.foregroundService,
            wakeLock = p[Keys.wakeLock] ?: d.wakeLock,
            showHiddenFiles = p[Keys.showHiddenFiles] ?: d.showHiddenFiles,
            terminalFontSize = (p[Keys.terminalFontSize] ?: d.terminalFontSize).coerceIn(9, 20),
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
            ),
        )
    }

    suspend fun <T> set(key: Preferences.Key<T>, value: T) { context.store.edit { it[key] = value } }
}
