package com.bloomcode.ide.hub

import android.content.Context
import org.json.JSONObject
import java.io.File

/** op: "edit" (changed when the draft differs from base), "new" (does not exist on GitHub yet) or "delete". */
class Draft(val repo: String, val path: String, val branch: String, val sha: String, val op: String)

/**
 * Remote files being edited without a clone. Draft text lives in filesDir/remote/<owner>__<repo>/<path> (so it survives
 * restarts and process death), the last text fetched from GitHub in filesDir/remote_base, and the bookkeeping in index.json.
 */
class RemoteDrafts(ctx: Context) {
    private val root = File(ctx.filesDir, "remote")
    private val baseRoot = File(ctx.filesDir, "remote_base")
    private val index = File(root, "index.json")

    private fun slug(repo: String) = repo.replace("/", "__")
    private fun key(repo: String, path: String) = "$repo|$path"

    private fun safe(path: String): String {
        val p = path.trim().trim('/')
        if (p.isEmpty() || p.split('/').any { it == ".." || it == "." || it.isEmpty() }) throw GhException("Invalid file path.")
        return p
    }

    fun draftFile(repo: String, path: String) = File(File(root, slug(repo)), safe(path))
    fun baseFile(repo: String, path: String) = File(File(baseRoot, slug(repo)), safe(path))

    @Synchronized private fun load(): JSONObject = try { if (index.exists()) JSONObject(index.readText()) else JSONObject() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { JSONObject() }
    @Synchronized private fun save(o: JSONObject) {
        root.mkdirs()
        val tmp = File(root, "index.tmp"); tmp.writeText(o.toString())
        if (!tmp.renameTo(index)) { index.delete(); tmp.renameTo(index) }
    }
    private fun put(repo: String, path: String, branch: String, sha: String, op: String) {
        val o = load()
        o.put(key(repo, path), JSONObject().put("repo", repo).put("path", path).put("branch", branch).put("sha", sha).put("op", op))
        save(o)
    }
    private fun toDraft(j: JSONObject) = Draft(j.getString("repo"), j.getString("path"), j.optString("branch"), j.optString("sha"), j.optString("op", "edit"))

    @Synchronized fun get(repo: String, path: String): Draft? = load().optJSONObject(key(repo, path))?.let { toDraft(it) }

    /** Creates or refreshes the draft for a file just fetched from GitHub. Unsaved local edits are kept. */
    @Synchronized fun open(repo: String, path: String, branch: String, remote: RemoteFile): File {
        val df = draftFile(repo, path); val bf = baseFile(repo, path)
        val e = get(repo, path)
        val keepLocal = e != null && e.op != "edit" || (e != null && df.exists() && bf.exists() && df.readText() != bf.readText())
        if (!keepLocal) {
            df.parentFile?.mkdirs(); bf.parentFile?.mkdirs()
            df.writeText(remote.text); bf.writeText(remote.text)
            put(repo, path, branch, remote.sha, "edit")
        }
        return df
    }

    @Synchronized fun newFile(repo: String, path: String, branch: String, text: String): File {
        val df = draftFile(repo, path)
        df.parentFile?.mkdirs(); df.writeText(text)
        put(repo, path, branch, "", "new")
        return df
    }

    @Synchronized fun markDelete(repo: String, path: String, branch: String, sha: String) {
        runCatching { draftFile(repo, path).delete() }
        put(repo, path, branch, sha, "delete")
    }

    @Synchronized fun discard(repo: String, path: String) {
        runCatching { draftFile(repo, path).delete(); baseFile(repo, path).delete() }
        val o = load(); o.remove(key(repo, path)); save(o)
    }

    fun text(d: Draft): String = draftFile(d.repo, d.path).let { if (it.exists()) it.readText() else "" }

    /** Drafts with something to commit. */
    @Synchronized fun changed(repo: String): List<Draft> {
        val o = load(); val out = ArrayList<Draft>()
        for (k in o.keys()) {
            val d = toDraft(o.getJSONObject(k))
            if (d.repo != repo) continue
            val dirty = when (d.op) {
                "edit" -> { val df = draftFile(d.repo, d.path); val bf = baseFile(d.repo, d.path); df.exists() && (!bf.exists() || df.readText() != bf.readText()) }
                else -> true
            }
            if (dirty) out += d
        }
        return out.sortedBy { it.path }
    }

    /** After a successful commit: the draft becomes the new base. */
    @Synchronized fun markCommitted(d: Draft, newSha: String, branch: String) {
        if (d.op == "delete") { discard(d.repo, d.path); return }
        val df = draftFile(d.repo, d.path); val bf = baseFile(d.repo, d.path)
        bf.parentFile?.mkdirs(); bf.writeText(if (df.exists()) df.readText() else "")
        put(d.repo, d.path, branch, newSha, "edit")
    }

    /** True for a file inside filesDir/remote (a remote draft opened in the editor). */
    fun isDraftPath(f: File) = f.path.startsWith(root.path + File.separator)

    /** The draft bookkeeping for an editor file, or null when [f] is not a remote draft. */
    fun forFile(f: File): Draft? {
        if (!isDraftPath(f)) return null
        val rel = f.path.removePrefix(root.path + File.separator).replace(File.separatorChar, '/')
        val path = rel.substringAfter('/', "")
        if (path.isEmpty()) return null
        // GitHub user names cannot contain "__", so the first one is the owner/repo separator.
        return get(rel.substringBefore('/').replaceFirst("__", "/"), path)
    }

    /**
     * After a queued commit was sent: [sentText] (null = file was deleted) becomes the new base. A draft the user kept
     * editing afterwards stays different from that base, so those edits are still shown as changes.
     */
    @Synchronized fun markSent(repo: String, path: String, sentText: String?, newSha: String, branch: String) {
        if (sentText == null) { if (get(repo, path)?.op == "delete") discard(repo, path); return }
        val bf = baseFile(repo, path)
        bf.parentFile?.mkdirs(); bf.writeText(sentText)
        put(repo, path, branch, newSha, "edit")
    }
}
