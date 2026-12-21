package com.bloomcode.ide.forge.workspace

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.bloomcode.ide.BloomApp
import com.bloomcode.ide.forge.data.DeployLink
import com.bloomcode.ide.forge.data.Store
import com.bloomcode.ide.hub.ChangeSpec
import com.bloomcode.ide.hub.GhException
import com.bloomcode.ide.hub.GhHttp
import com.bloomcode.ide.hub.GhHttp.friendly
import com.bloomcode.ide.hub.GhRepos
import com.bloomcode.ide.hub.SecretGuard
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Pushes a BotForge project to its GitHub repository so a host that is connected to that repository (Wispbyte, for example) picks the change up.
 * Only files that changed since the last push are sent, in one commit. `.env`, `data.json`, `node_modules` and anything the Secret Guard flags never leave the phone.
 */
object Deploy {
    class Result(val ok: Boolean, val message: String, val files: Int = 0)

    private const val MAX_FILES = 400
    private const val MAX_FILE_BYTES = 1_000_000L
    private val SKIP_DIRS = setOf("node_modules", "__pycache__", ".git", ".venv", "venv", ".idea", ".vscode")
    private val SKIP_FILES = setOf(".env", "data.json", ".DS_Store")

    private lateinit var app: Application
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val timers = HashMap<String, Runnable>()

    fun init(application: Application) { app = application }

    private val prefs get() = app.getSharedPreferences("botforge_deploy", Context.MODE_PRIVATE)
    private val secrets get() = (app as BloomApp).container.secrets
    private val guardOn get() = (app as BloomApp).container.hubPrefs.guardEnabled

    // ------------------------------------------------------------------------------------------ what would be pushed

    private fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Project-relative path -> content hash of every file that may be pushed. */
    private fun snapshot(botId: String): Map<String, ByteArray> {
        val root = Workspace.dir(botId)
        val out = LinkedHashMap<String, ByteArray>()
        root.walkTopDown().onEnter { it.name !in SKIP_DIRS }.forEach { f ->
            if (!f.isFile || f.name in SKIP_FILES || f.length() > MAX_FILE_BYTES) return@forEach
            val rel = f.relativeTo(root).invariantSeparatorsPath
            if (out.size < MAX_FILES) out[rel] = f.readBytes()
        }
        return out
    }

    private fun manifest(botId: String): Map<String, String> = try {
        val o = JSONObject(prefs.getString("m:$botId", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    } catch (_: Exception) { emptyMap() }

    private fun saveManifest(botId: String, m: Map<String, String>) {
        prefs.edit().putString("m:$botId", JSONObject(m).toString()).apply()
    }

    /** Files that differ from the last push (changed, new or deleted). Cheap enough to call when the screen opens. */
    fun pending(botId: String): Int {
        val old = manifest(botId)
        val now = snapshot(botId).mapValues { sha(it.value) }
        return now.count { old[it.key] != it.value } + old.keys.count { it !in now }
    }

    // ------------------------------------------------------------------------------------------------- pushing

    /** Blocking. Call from a background thread (or use [pushAsync]). */
    fun push(botId: String, message: String = "Update from BotForge"): Result {
        val bot = Store.bot(botId) ?: return Result(false, "Project not found.")
        val link = bot.deploy
        if (!link.linked) return Result(false, "Link a GitHub repository first.")
        val token = secrets.gitToken() ?: return Result(false, "Sign in to GitHub first (Hub > GitHub).")
        Sync.flush() // make sure the files on disk are current
        return try {
            val now = snapshot(botId)
            val hashes = now.mapValues { sha(it.value) }
            val old = manifest(botId)
            val changed = now.filter { old[it.key] != hashes[it.key] }.keys.toList()
            val removed = old.keys.filter { it !in now }
            if (changed.isEmpty() && removed.isEmpty()) return record(botId, Result(true, "Already up to date."))

            if (guardOn) {
                val bad = changed.flatMap { SecretGuard.scanBytes(it, now.getValue(it)) }
                if (bad.isNotEmpty()) return record(botId, Result(false, "Blocked: possible secret in ${bad.map { it.file }.distinct().take(3).joinToString(", ")}. Nothing was pushed."))
            }

            val specs = changed.map { ChangeSpec(it, now.getValue(it)) } + removed.map { ChangeSpec(it, null) }
            try {
                GhRepos.commitFiles(token, link.repo, link.branch, message, specs)
            } catch (e: GhException) {
                // An empty repository has no branch yet. Creating one file through the contents API makes the first commit.
                if (e.code != 409) throw e
                val first = changed.firstOrNull() ?: throw e
                GhRepos.putFile(token, link.repo, first, String(now.getValue(first), Charsets.UTF_8), null, message, link.branch)
                val rest = specs.filter { it.path != first }
                if (rest.isNotEmpty()) GhRepos.commitFiles(token, link.repo, link.branch, message, rest)
            }
            saveManifest(botId, hashes)
            record(botId, Result(true, "Pushed ${specs.size} file" + (if (specs.size == 1) "" else "s") + " to ${link.repo}.", specs.size))
        } catch (e: Exception) {
            record(botId, Result(false, friendly(e)))
        }
    }

    private fun record(botId: String, r: Result): Result {
        Store.mutateBotSilently(botId) { b -> b.copy(deploy = b.deploy.copy(lastPush = if (r.ok) System.currentTimeMillis() else b.deploy.lastPush, lastResult = r.message)) }
        return r
    }

    fun pushAsync(botId: String, message: String = "Update from BotForge", done: (Result) -> Unit) {
        io.execute { val r = push(botId, message); main.post { done(r) } }
    }

    // ------------------------------------------------------------------------------------------------ auto push

    /** Called by Sync after it wrote a project's files. With auto-push on, pushes once things have been quiet for a while. */
    fun afterWrite(botId: String) {
        val link = Store.bot(botId)?.deploy ?: return
        if (!link.auto || !link.linked) return
        main.post {
            timers.remove(botId)?.let { main.removeCallbacks(it) }
            val r = Runnable { timers.remove(botId); io.execute { push(botId, "Update from BotForge (auto)") } }
            timers[botId] = r
            main.postDelayed(r, 20_000L)
        }
    }

    // ------------------------------------------------------------------------------------------ repository choices

    class RepoChoice(val fullName: String, val branch: String, val isPrivate: Boolean)

    /** Repositories the signed-in user can push to. Blocking. */
    fun repos(): List<RepoChoice> {
        val token = secrets.gitToken() ?: throw GhException("Sign in to GitHub first (Hub > GitHub).", 401)
        return GhRepos.listRepos(token).map { RepoChoice(it.fullName, it.defaultBranch.ifBlank { "main" }, it.isPrivate) }
    }

    /** Creates a private repository (with a README, so the branch exists) and returns it. Blocking. */
    fun createRepo(name: String): RepoChoice {
        val token = secrets.gitToken() ?: throw GhException("Sign in to GitHub first (Hub > GitHub).", 401)
        val slug = name.trim().lowercase().replace(Regex("[^a-z0-9._-]+"), "-").trim('-').ifEmpty { "my-discord-bot" }.take(80)
        val r = GhHttp.request("POST", GhHttp.api("/user/repos"), token,
            json = JSONObject().put("name", slug).put("private", true).put("auto_init", true).put("description", "Discord bot made with BotForge"))
        if (!r.ok) throw GhHttp.failure(r)
        val o = r.json()
        return RepoChoice(o.optString("full_name"), o.optString("default_branch", "main").ifBlank { "main" }, o.optBoolean("private", true))
    }

    fun link(botId: String, repo: RepoChoice) =
        Store.mutateBotSilently(botId) { it.copy(deploy = DeployLink(repo.fullName, repo.branch, it.deploy.auto, 0, "")) }
            .also { prefs.edit().remove("m:$botId").apply() }

    fun unlink(botId: String) {
        Store.mutateBotSilently(botId) { it.copy(deploy = DeployLink()) }
        prefs.edit().remove("m:$botId").apply()
    }

    fun setAuto(botId: String, on: Boolean) = Store.mutateBotSilently(botId) { it.copy(deploy = it.deploy.copy(auto = on)) }
}
