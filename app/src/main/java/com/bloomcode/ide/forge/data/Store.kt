package com.bloomcode.ide.forge.data

import android.content.Context
import android.content.SharedPreferences
import com.bloomcode.ide.forge.ForgeBridge
import com.bloomcode.ide.forge.workspace.Sync
import com.bloomcode.ide.forge.workspace.Workspace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * Projects (bots) and their designs live in one small JSON file. Every project also has a folder of real source files
 * (see workspace/Sync.kt). Normal mutators tell Sync to write those files; the *Silently ones are used by Sync itself
 * when it reads a change back from a file, so the two directions never trigger each other.
 */
object Store {
    private lateinit var file: File
    private lateinit var appCtx: Context
    private val io = Executors.newSingleThreadExecutor()
    private val _bots = MutableStateFlow<List<Bot>>(emptyList())
    private val _designs = MutableStateFlow<List<Design>>(emptyList())
    val bots: StateFlow<List<Bot>> = _bots
    val designs: StateFlow<List<Design>> = _designs

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        file = File(ctx.filesDir, "botforge.json")
        try {
            if (file.exists()) {
                val root = JSONObject(file.readText())
                val b = root.optJSONArray("bots") ?: JSONArray()
                val d = root.optJSONArray("designs") ?: JSONArray()
                _bots.value = (0 until b.length()).mapNotNull { b.optJSONObject(it) }.map { botFromJson(it) }
                _designs.value = (0 until d.length()).mapNotNull { d.optJSONObject(it) }.map { designFromJson(it) }
            }
        } catch (_: Exception) { /* a corrupt file must never crash the app */ }
        migrate()
    }

    private fun usesDesign(steps: List<Step>, id: String): Boolean =
        steps.any { (it.p("design") == id && (it.type == StepType.Embed || it.type == StepType.V2)) || usesDesign(it.then, id) || usesDesign(it.otherwise, id) }

    /** Designs used to be global. Hand each one to the project that uses it (or the first project). */
    private fun migrate() {
        val bots = _bots.value
        if (bots.isEmpty()) return
        _designs.value = _designs.value.map { d ->
            if (d.botId.isNotEmpty() && bots.any { it.id == d.botId }) d
            else d.copy(botId = bots.firstOrNull { b -> b.flows.any { usesDesign(it.steps, d.id) } }?.id ?: bots.first().id)
        }
    }

    private fun persist() {
        val snapshot = JSONObject().put("bots", JSONArray(_bots.value.map { it.toJson() })).put("designs", JSONArray(_designs.value.map { it.toJson() })).toString()
        io.execute { try { file.writeText(snapshot) } catch (_: Exception) {} }
    }

    /**
     * A project folder can be deleted from BloomCode's Projects tab. Forget the bots whose folder is gone so they are not brought
     * back as empty projects. Called at start and whenever the portal opens.
     */
    @Synchronized fun pruneWithoutFolder() {
        val gone = _bots.value.filter { !Workspace.hasProject(it.id) }.map { it.id }.toSet()
        if (gone.isEmpty()) return
        _bots.value = _bots.value.filter { it.id !in gone }
        _designs.value = _designs.value.filter { it.botId !in gone }
        persist()
    }

    fun bot(id: String?) = _bots.value.firstOrNull { it.id == id }
    fun design(id: String?) = _designs.value.firstOrNull { it.id == id }
    fun designsOf(botId: String) = _designs.value.filter { it.botId == botId }

    // ------------------------------------------------------------------------------------------------- projects

    @Synchronized fun addBot(bot: Bot) {
        // Designs made before any project existed belong to the first project.
        _designs.value = _designs.value.map { if (it.botId.isEmpty()) it.copy(botId = bot.id) else it }
        _bots.value = listOf(bot) + _bots.value; persist(); Sync.schedule(bot.id)
        // The folder exists from the start so BloomCode lists the project right away.
        Workspace.dir(bot.id); ForgeBridge.register(bot)
    }

    @Synchronized fun updateBot(id: String, f: (Bot) -> Bot) {
        val oldName = bot(id)?.name
        _bots.value = _bots.value.map { if (it.id == id) f(it).copy(updated = System.currentTimeMillis()) else it }; persist(); Sync.schedule(id)
        bot(id)?.let { if (it.name != oldName) ForgeBridge.register(it) }
    }

    @Synchronized fun deleteBot(id: String) {
        val icon = bot(id)?.icon.orEmpty()
        _bots.value = _bots.value.filter { it.id != id }
        _designs.value = _designs.value.filter { it.botId != id }
        persist(); Sync.deleteProject(id); ForgeBridge.forget(id)
        if (icon.isNotEmpty()) BotIcons.delete(appCtx, icon)
    }

    // ------------------------------------------------------------------------------------------------ features

    @Synchronized fun addFlow(botId: String, flow: Flow) = updateBot(botId) { it.copy(flows = it.flows + flow) }
    @Synchronized fun updateFlow(botId: String, flowId: String, f: (Flow) -> Flow) = updateBot(botId) { b -> b.copy(flows = b.flows.map { if (it.id == flowId) f(it) else it }) }

    @Synchronized fun deleteFlow(botId: String, flowId: String) {
        val file = bot(botId)?.flows?.firstOrNull { it.id == flowId }?.file.orEmpty()
        updateBot(botId) { b -> b.copy(flows = b.flows.filter { it.id != flowId }) }
        if (file.isNotEmpty()) Sync.deleteFile(botId, file)
    }

    // ------------------------------------------------------------------------------------------------ designs

    @Synchronized fun addDesign(d: Design) { _designs.value = listOf(d) + _designs.value; persist(); Sync.schedule(d.botId) }
    @Synchronized fun updateDesign(id: String, f: (Design) -> Design) {
        val old = design(id) ?: return
        _designs.value = _designs.value.map { if (it.id == id) f(it) else it }; persist(); Sync.schedule(old.botId)
    }
    @Synchronized fun deleteDesign(id: String) {
        val d = design(id) ?: return
        _designs.value = _designs.value.filter { it.id != id }; persist(); Sync.schedule(d.botId)
        if (d.file.isNotEmpty()) Sync.deleteFile(d.botId, d.file)
    }

    // ----------------------------------------------------------------------- used by Sync (no write-back loop)

    @Synchronized fun mutateBotSilently(id: String, f: (Bot) -> Bot) { _bots.value = _bots.value.map { if (it.id == id) f(it) else it }; persist() }
    @Synchronized fun upsertFlowSilently(botId: String, flow: Flow) = mutateBotSilently(botId) { b ->
        if (b.flows.any { it.id == flow.id }) b.copy(flows = b.flows.map { if (it.id == flow.id) flow else it }) else b.copy(flows = b.flows + flow)
    }
    @Synchronized fun removeFlowSilently(botId: String, flowId: String) = mutateBotSilently(botId) { b -> b.copy(flows = b.flows.filter { it.id != flowId }) }
    @Synchronized fun upsertDesignSilently(d: Design) {
        _designs.value = if (_designs.value.any { it.id == d.id }) _designs.value.map { if (it.id == d.id) d else it } else listOf(d) + _designs.value
        persist()
    }
    @Synchronized fun removeDesignSilently(id: String) { _designs.value = _designs.value.filter { it.id != id }; persist() }

    /** Remembers which file each feature/design now lives in. */
    @Synchronized fun applyLinks(botId: String, flowFiles: Map<String, String>, designFiles: Map<String, String>) {
        if (flowFiles.isNotEmpty()) mutateBotSilently(botId) { b -> b.copy(flows = b.flows.map { f -> flowFiles[f.id]?.let { f.copy(file = it) } ?: f }) }
        if (designFiles.isNotEmpty()) { _designs.value = _designs.value.map { d -> designFiles[d.id]?.let { d.copy(file = it) } ?: d }; persist() }
    }
}

data class RpcSettings(
    val enabled: Boolean = true, val privateMode: Boolean = false, val showProject: Boolean = true,
    val showDetail: Boolean = true,
)

data class AppSettings(
    val accent: Int = 0, val blackBackground: Boolean = true, val animations: Boolean = true, val theme: Int = 0, // 0 dark, 1 light, 2 system
    val webhookUrl: String = "", val overlayOn: Boolean = false,
    val mode: String = "bloom", // "bloom" or "forge": the mode the app was in when it was closed
    val lastBotId: String = "", val lastFlowId: String = "", val lastDesignId: String = "",
    val rpc: RpcSettings = RpcSettings(),
)

object Prefs {
    private lateinit var sp: SharedPreferences
    private val _s = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _s

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("botforge", Context.MODE_PRIVATE)
        val d = AppSettings()
        _s.value = AppSettings(
            accent = sp.getInt("accent3", d.accent), blackBackground = sp.getBoolean("black", d.blackBackground),
            animations = sp.getBoolean("anim", d.animations), theme = sp.getInt("theme", d.theme),
            webhookUrl = sp.getString("webhook", "") ?: "", overlayOn = sp.getBoolean("overlay", false),
            mode = sp.getString("mode", "bloom") ?: "bloom", lastBotId = sp.getString("lastBot", "") ?: "", lastFlowId = sp.getString("lastFlow", "") ?: "", lastDesignId = sp.getString("lastDesign", "") ?: "",
            rpc = RpcSettings(sp.getBoolean("rpcOn", true), sp.getBoolean("rpcPrivate", false), sp.getBoolean("rpcBot", true), sp.getBoolean("rpcDetail", true)),
        )
    }

    fun update(f: (AppSettings) -> AppSettings) {
        val s = f(_s.value); _s.value = s
        sp.edit().putInt("accent3", s.accent).putBoolean("black", s.blackBackground).putBoolean("anim", s.animations).putInt("theme", s.theme)
            .putString("webhook", s.webhookUrl).putBoolean("overlay", s.overlayOn)
            .putString("mode", s.mode).putString("lastBot", s.lastBotId).putString("lastFlow", s.lastFlowId).putString("lastDesign", s.lastDesignId)
            .putBoolean("rpcOn", s.rpc.enabled).putBoolean("rpcPrivate", s.rpc.privateMode).putBoolean("rpcBot", s.rpc.showProject)
            .putBoolean("rpcDetail", s.rpc.showDetail).apply()
    }
}
