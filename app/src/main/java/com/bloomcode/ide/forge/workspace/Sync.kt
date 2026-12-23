package com.bloomcode.ide.forge.workspace

import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import com.bloomcode.ide.forge.data.*
import org.json.JSONObject

/**
 * Keeps features/designs and their source files the same thing.
 *
 *  - app → file: every change in a project is written to its files a moment later ([schedule]; [flush] writes right now).
 *  - file → app: [pullFile] reads one file after it was saved; [reconcile] reads the whole project (new files become features,
 *    renamed files stay linked, deleted files remove their feature). It runs whenever a project is opened or files were changed.
 *
 * A feature file whose code was edited by hand is left alone ("custom"): only its header is refreshed.
 * Everything here runs under one lock, so app edits, file edits and background writes can never interleave.
 */
object Sync {
    private const val TAG = "BotForgeSync"
    private const val DELAY_MS = 350L
    private val lock = Any()
    private val thread = HandlerThread("botforge-sync").also { it.start() }
    private val handler = Handler(thread.looper)
    private val pending = LinkedHashSet<String>()

    private val runPending = Runnable {
        val ids = synchronized(pending) { pending.toList().also { pending.clear() } }
        for (id in ids) pushNow(id)
    }

    /** Write this project's files shortly (changes made in quick succession are written once). */
    fun schedule(botId: String) {
        if (botId.isEmpty()) return
        synchronized(pending) { pending.add(botId) }
        handler.removeCallbacks(runPending)
        handler.postDelayed(runPending, DELAY_MS)
    }

    /** Writes everything that is still waiting, on the calling thread. */
    fun flush() { handler.removeCallbacks(runPending); runPending.run() }

    fun pushNow(botId: String) { synchronized(lock) { push(botId) } }

    /** Called once at start: projects that have no folder yet (new, or from an older BotForge) get their files. */
    fun bootstrap() {
        handler.post {
            synchronized(lock) {
                for (b in Store.bots.value) if (!Workspace.hasProject(b.id) && (b.flows.isNotEmpty() || Store.designsOf(b.id).isNotEmpty())) push(b.id)
            }
        }
    }

    fun deleteProject(botId: String) {
        synchronized(lock) { synchronized(pending) { pending.remove(botId) }; Workspace.deleteProject(botId) }
    }

    fun deleteFile(botId: String, rel: String) {
        synchronized(lock) { try { Workspace.delete(botId, rel) } catch (_: Exception) {} }
    }

    /** "Regenerate code from steps": throws away hand-written code in a feature's file and links it to the steps again. */
    fun regenerate(botId: String, flowId: String) {
        synchronized(lock) {
            val bot = Store.bot(botId) ?: return
            val f = bot.flows.firstOrNull { it.id == flowId }?.copy(custom = false) ?: return
            Store.upsertFlowSilently(botId, f)
            if (f.file.isNotEmpty()) Workspace.write(botId, f.file, Codegen.flowFile(bot, f, Store.designsOf(botId)))
            push(botId)
        }
    }

    // ============================================================================================ app → files

    private fun writeIfChanged(botId: String, rel: String, text: String) {
        val cur = try { Workspace.read(botId, rel) } catch (_: Exception) { null }
        if (cur != text) Workspace.write(botId, rel, text)
    }

    private fun ownedBy(botId: String, rel: String, id: String, design: Boolean): Boolean = try {
        val text = Workspace.read(botId, rel).replace("\r\n", "\n")
        if (design) JSONObject(text).optJSONObject("botforge")?.optString("id") == id else Codegen.parse(text)?.json?.optString("id") == id
    } catch (_: Exception) { false }

    private fun push(botId: String) {
        val bot = Store.bot(botId) ?: return
        val l = bot.lang
        val designs = Store.designsOf(botId)
        try {
            // presence.json exists only while the bot has a status/activity set; resetting it removes the file.
            if (bot.presence.isDefault) {
                val cur = try { Workspace.read(botId, "presence.json") } catch (_: Exception) { null }
                if (cur != null && cur.contains("\"botforge\"")) Workspace.delete(botId, "presence.json")
            } else writeIfChanged(botId, "presence.json", Codegen.presenceFile(bot.presence))

            val used = HashSet<String>()
            val dLinks = HashMap<String, String>()
            for (d in designs) {
                var n = 1
                var path = Codegen.designPath(l, d, n)
                while (path in used || (path != d.file && Workspace.exists(botId, path) && !ownedBy(botId, path, d.id, true))) path = Codegen.designPath(l, d, ++n)
                used.add(path)
                if (d.file.isNotEmpty() && d.file != path) Workspace.move(botId, d.file, path)
                writeIfChanged(botId, path, Codegen.designFile(d))
                if (path != d.file) dLinks[d.id] = path
            }

            val fLinks = HashMap<String, String>()
            val handEdited = ArrayList<Flow>()
            for (f in bot.flows) {
                // A file BotForge didn't write (uploaded code with no header) is never touched or moved.
                if (f.custom && f.file.isNotEmpty() && Workspace.exists(botId, f.file) &&
                    Codegen.parse(Workspace.read(botId, f.file).replace("\r\n", "\n")) == null) { used.add(f.file); continue }
                var n = 1
                var path = Codegen.flowPath(l, f, n)
                while (path in used || (path != f.file && Workspace.exists(botId, path) && !ownedBy(botId, path, f.id, false))) path = Codegen.flowPath(l, f, ++n)
                used.add(path)
                if (f.file.isNotEmpty() && f.file != path) Workspace.move(botId, f.file, path)
                val cur = if (Workspace.exists(botId, path)) Workspace.read(botId, path) else null
                // Safety net: a file edited outside BotForge since the last sync is never overwritten.
                var custom = f.custom
                if (!custom && cur != null) {
                    val p = Codegen.parse(cur.replace("\r\n", "\n"))
                    if (p != null && p.hash != null && p.hash != Codegen.hash(p.body)) { custom = true; handEdited.add(f.copy(custom = true)) }
                }
                val text = if (custom && cur != null) Codegen.replaceHeader(l, cur, f) else Codegen.flowFile(bot, f, designs)
                if (text != cur) Workspace.write(botId, path, text)
                if (path != f.file) fLinks[f.id] = path
            }
            for (f in handEdited) Store.upsertFlowSilently(botId, f)
            Store.applyLinks(botId, fLinks, dLinks)
            if (bot.flows.any { it.kind == FlowKind.Event && it.event == EventType.MemberLeave }) {
                for (path in Scaffold.entryPoints) if (Workspace.exists(botId, path)) Scaffold.upgrade(path, Workspace.read(botId, path))?.let { Workspace.write(botId, path, it) }
            }
            Deploy.afterWrite(botId)
        } catch (e: Exception) { Log.w(TAG, "push failed: ${e.message}") }
    }

    // ============================================================================================ files → app

    /** Reads one saved file back into the app. Returns a short message for the UI, or null when nothing changed. */
    fun pullFile(botId: String, rel: String): String? = synchronized(lock) { pull(botId, rel) }

    private fun pull(botId: String, rel: String): String? {
        val bot = Store.bot(botId) ?: return null
        return try {
            when {
                rel == "config.json" -> pullConfig(botId, bot)
                rel == "presence.json" -> pullPresence(botId, bot)
                rel.endsWith(".json") -> pullDesign(botId, bot, rel)
                rel.endsWith("." + Codegen.ext(bot.lang)) && !rel.endsWith(".d.ts") -> pullFlow(botId, bot, rel)
                else -> null
            }
        } catch (e: Exception) { Log.w(TAG, "pull failed: ${e.message}"); null }
    }

    private fun pullPresence(botId: String, bot: Bot): String? {
        val p = Codegen.presenceFromFile(JSONObject(Workspace.read(botId, "presence.json"))) ?: return null
        if (p == bot.presence) return null
        Store.mutateBotSilently(botId) { it.copy(presence = p) }
        return "Bot status updated from presence.json"
    }

    private fun pullConfig(botId: String, bot: Bot): String? {
        val o = JSONObject(Workspace.read(botId, "config.json"))
        val prefix = o.optString("prefix", bot.prefix).take(3).ifEmpty { bot.prefix }
        val botName = o.optString("botName", bot.botName)
        if (prefix == bot.prefix && botName == bot.botName) return null
        Store.mutateBotSilently(botId) { it.copy(prefix = prefix, botName = botName) }
        return "Project settings updated from config.json"
    }

    private fun pullFlow(botId: String, bot: Bot, rel: String): String? {
        val text = Workspace.read(botId, rel).replace("\r\n", "\n")
        val parsed = Codegen.parse(text)
        val byFile = bot.flows.firstOrNull { it.file == rel }
        val dirKind = Codegen.flowKindOf(bot.lang, rel)
        if (parsed == null) {
            if (byFile != null) {
                if (!byFile.custom) Store.upsertFlowSilently(botId, byFile.copy(custom = true))
                return if (byFile.custom) null else "Header not readable: treated as hand-written code"
            }
            // An uploaded file inside commands/, prefix/ or events/ becomes a feature; its code is kept exactly as it is.
            if (dirKind == null) return null
            val f = Codegen.adoptFlow(bot.lang, dirKind, rel, text)
            Store.upsertFlowSilently(botId, f)
            return "Added “${f.name}” from the file"
        }
        // A BotForge file dropped anywhere in the project keeps its own kind; push then files it in the right folder.
        val kind = dirKind ?: FlowKind.of(parsed.json.optString("kind"))
        val pf = flowFromJson(parsed.json).copy(kind = kind)
        var target = bot.flows.firstOrNull { it.id == pf.id }
        var flow = pf
        // The same feature id in two files means the file was copied: the copy becomes its own feature.
        if (target != null && target.file.isNotEmpty() && target.file != rel && Workspace.exists(botId, target.file)) {
            flow = pf.copy(id = newId()); target = null
        }
        val bodyOk = parsed.hash != null && parsed.hash == Codegen.hash(parsed.body)
        val changed = target == null || target.toJson(false).toString() != pf.toJson(false).toString()
        val wasCustom = target?.custom ?: false
        Store.upsertFlowSilently(botId, flow.copy(file = rel, custom = !bodyOk))
        if (changed || wasCustom != !bodyOk) push(botId)
        return when {
            changed && target == null -> "Added “${flow.name}” as a new feature"
            changed -> "Feature updated from the file"
            !bodyOk -> "Saved. This feature is now marked as edited in code"
            else -> null
        }
    }

    private fun pullDesign(botId: String, bot: Bot, rel: String): String? {
        val root = try { JSONObject(Workspace.read(botId, rel)) } catch (_: Exception) { return null }
        val spec = root.optJSONObject("botforge")
        if (spec == null) {
            // A plain embed/message JSON uploaded into designs/ becomes a design (the file is rewritten in BotForge's format).
            if (!Codegen.isDesignFile(bot.lang, rel) || Store.designsOf(botId).any { it.file == rel }) return null
            val d = Codegen.adoptDesign(botId, rel, root) ?: return null
            Store.upsertDesignSilently(d)
            push(botId)
            return "Added “${d.name}” as an embed design"
        }
        val pd = designFromJson(spec)
        var target = Store.design(pd.id)
        var d = pd
        if (target != null && (target.botId != botId || (target.file.isNotEmpty() && target.file != rel && Workspace.exists(botId, target.file)))) {
            d = pd.copy(id = newId()); target = null
        }
        val changed = target == null || target.toJson(false).toString() != pd.toJson(false).toString()
        if (target != null && !changed && target.file == rel) return null
        Store.upsertDesignSilently(d.copy(botId = botId, file = rel))
        push(botId)
        return if (target == null) "Added “${d.name}” as a new design" else "Design updated from the file"
    }

    /**
     * Reads the whole project: new/changed/renamed files update features, deleted files remove them. Call it when a project
     * is opened and after anything touched its files (upload, extract, move, delete…).
     */
    fun reconcile(botId: String) {
        synchronized(lock) {
            flush()
            val bot0 = Store.bot(botId) ?: return
            val l = bot0.lang
            pull(botId, "config.json")
            // Read every source/JSON file in the project (not just the feature folders), so uploads land as features wherever they were put.
            val skip = setOf("node_modules", "__pycache__", ".git", ".venv", "venv", "dist")
            val ext = "." + Codegen.ext(l)
            fun walk(dir: String, depth: Int) {
                if (depth > 5) return
                for (e in Workspace.list(botId, dir)) {
                    if (e.dir) { if (e.name !in skip) walk(e.path, depth + 1) }
                    else if (e.size < 400_000 && e.path != "config.json" && (e.name.endsWith(".json") || e.name.endsWith(ext))) pull(botId, e.path)
                }
            }
            walk("", 0)

            // Deleting presence.json clears the bot's status.
            val pb = Store.bot(botId) ?: return
            if (!pb.presence.isDefault && !Workspace.exists(botId, "presence.json")) Store.mutateBotSilently(botId) { it.copy(presence = BotPresence()) }

            // A feature whose file is gone is deleted with it.
            val bot = Store.bot(botId) ?: return
            for (f in bot.flows) if (f.file.isNotEmpty() && !Workspace.exists(botId, f.file)) Store.removeFlowSilently(botId, f.id)
            for (d in Store.designsOf(botId)) if (d.file.isNotEmpty() && !Workspace.exists(botId, d.file)) Store.removeDesignSilently(d.id)
            push(botId)
        }
    }
}
