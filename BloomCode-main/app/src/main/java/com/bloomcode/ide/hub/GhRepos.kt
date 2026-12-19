package com.bloomcode.ide.hub

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class Repo(val fullName: String, val isPrivate: Boolean, val defaultBranch: String, val pushedAt: String, val description: String)
class Entry(val name: String, val path: String, val isDir: Boolean, val size: Long, val sha: String)
class RemoteFile(val text: String, val sha: String)
/** [content] null means "delete this path". */
class ChangeSpec(val path: String, val content: ByteArray?)
class ConflictException(message: String) : GhException(message, 409)

private fun JSONObject.str(k: String) = if (isNull(k)) "" else optString(k)

/** GitHub REST calls for browsing and committing without a clone. All blocking: call from a background thread. */
object GhRepos {
    const val MAX_EDIT_BYTES = 1_500_000L

    private fun enc(path: String) = path.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun ok(r: HttpResult): HttpResult { if (!r.ok) throw GhHttp.failure(r); return r }
    private fun tok(token: String?) = token ?: throw GhException("Sign in to GitHub first (Hub > GitHub).", 401)

    fun listRepos(token: String?): List<Repo> {
        val t = tok(token); val out = ArrayList<Repo>()
        for (page in 1..3) {
            val arr = JSONArray(ok(GhHttp.request("GET", GhHttp.api("/user/repos?sort=pushed&direction=desc&per_page=100&page=$page"), t)).body)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out += Repo(o.getString("full_name"), o.optBoolean("private"), o.str("default_branch").ifEmpty { "main" }, o.str("pushed_at"), o.str("description"))
            }
            if (arr.length() < 100) break
        }
        return out
    }

    fun branches(token: String?, repo: String, default: String): List<String> {
        val arr = JSONArray(ok(GhHttp.request("GET", GhHttp.api("/repos/$repo/branches?per_page=100"), tok(token))).body)
        val names = (0 until arr.length()).map { arr.getJSONObject(it).getString("name") }
        return (listOf(default) + names.filter { it != default }).distinct()
    }

    fun listDir(token: String?, repo: String, path: String, ref: String): List<Entry> {
        val base = if (path.isEmpty()) "/repos/$repo/contents" else "/repos/$repo/contents/${enc(path)}"
        val body = ok(GhHttp.request("GET", GhHttp.api("$base?ref=${q(ref)}"), tok(token))).body
        val arr = try { JSONArray(body) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { throw GhException("That is a file, not a folder.") }
        val out = (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Entry(o.getString("name"), o.getString("path"), o.str("type") == "dir", o.optLong("size"), o.str("sha"))
        }
        return out.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
    }

    fun getFile(token: String?, repo: String, path: String, ref: String): RemoteFile {
        val t = tok(token)
        val url = GhHttp.api("/repos/$repo/contents/${enc(path)}?ref=${q(ref)}")
        val j = try { JSONObject(ok(GhHttp.request("GET", url, t)).body) } catch (e: GhException) { throw e } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { throw GhException("That is a folder, not a file.") }
        if (j.str("type") != "file") throw GhException("That is not a regular file (it may be a link or submodule).")
        val size = j.optLong("size")
        if (size > MAX_EDIT_BYTES) throw GhException("Too large to edit here (${size / 1024} KB; the limit is 1.5 MB).")
        val bytes = if (j.str("encoding") == "base64" && j.str("content").isNotEmpty()) Base64.decode(j.getString("content"), Base64.DEFAULT)
        else ok(GhHttp.request("GET", url, t, accept = "application/vnd.github.raw+json")).body.toByteArray(Charsets.UTF_8)
        if (bytes.take(8192).any { it == 0.toByte() }) throw GhException("Binary file: it cannot be edited as text.")
        return RemoteFile(String(bytes, Charsets.UTF_8), j.getString("sha"))
    }

    /** Creates or updates one file in one commit (Contents API). Returns the file's new blob sha. */
    fun putFile(token: String?, repo: String, path: String, text: String, sha: String?, message: String, branch: String): String {
        val body = JSONObject().put("message", message).put("branch", branch)
            .put("content", Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
        if (!sha.isNullOrEmpty()) body.put("sha", sha)
        val r = GhHttp.request("PUT", GhHttp.api("/repos/$repo/contents/${enc(path)}"), tok(token), json = body)
        if (r.code == 409 || (r.code == 422 && r.json().str("message").contains("sha", true))) throw ConflictException("$path changed on GitHub since you opened it.")
        return ok(r).json().getJSONObject("content").getString("sha")
    }

    fun deleteFile(token: String?, repo: String, path: String, sha: String, message: String, branch: String) {
        val body = JSONObject().put("message", message).put("sha", sha).put("branch", branch)
        val r = GhHttp.request("DELETE", GhHttp.api("/repos/$repo/contents/${enc(path)}"), tok(token), json = body)
        if (r.code == 409) throw ConflictException("$path changed on GitHub since you opened it.")
        ok(r)
    }

    fun createBranch(token: String?, repo: String, name: String, from: String) {
        val t = tok(token)
        val sha = ok(GhHttp.request("GET", GhHttp.api("/repos/$repo/git/ref/heads/${enc(from)}"), t)).json().getJSONObject("object").getString("sha")
        val r = GhHttp.request("POST", GhHttp.api("/repos/$repo/git/refs"), t, json = JSONObject().put("ref", "refs/heads/$name").put("sha", sha))
        if (r.code == 422) throw GhException("The branch \"$name\" already exists.")
        ok(r)
    }

    /** Several files in ONE commit via the Git Data API. Returns blob shas by path (deleted paths are absent). */
    fun commitFiles(token: String?, repo: String, branch: String, message: String, changes: List<ChangeSpec>): Map<String, String> {
        val t = tok(token)
        fun post(path: String, j: JSONObject) = ok(GhHttp.request("POST", GhHttp.api("/repos/$repo$path"), t, json = j)).json()
        val parent = ok(GhHttp.request("GET", GhHttp.api("/repos/$repo/git/ref/heads/${enc(branch)}"), t)).json().getJSONObject("object").getString("sha")
        val baseTree = ok(GhHttp.request("GET", GhHttp.api("/repos/$repo/git/commits/$parent"), t)).json().getJSONObject("tree").getString("sha")
        val entries = JSONArray(); val blobs = HashMap<String, String>()
        for (c in changes) {
            val e = JSONObject().put("path", c.path).put("mode", "100644").put("type", "blob")
            if (c.content == null) e.put("sha", JSONObject.NULL)
            else {
                val sha = post("/git/blobs", JSONObject().put("content", Base64.encodeToString(c.content, Base64.NO_WRAP)).put("encoding", "base64")).getString("sha")
                blobs[c.path] = sha; e.put("sha", sha)
            }
            entries.put(e)
        }
        val tree = post("/git/trees", JSONObject().put("base_tree", baseTree).put("tree", entries)).getString("sha")
        val commit = post("/git/commits", JSONObject().put("message", message).put("tree", tree).put("parents", JSONArray().put(parent))).getString("sha")
        val r = GhHttp.request("PATCH", GhHttp.api("/repos/$repo/git/refs/heads/${enc(branch)}"), t, json = JSONObject().put("sha", commit).put("force", false))
        if (r.code == 422 || r.code == 409) throw ConflictException("The branch \"$branch\" moved on GitHub while you were committing.")
        ok(r)
        return blobs
    }

    fun createPr(token: String?, repo: String, title: String, head: String, base: String): String {
        val r = GhHttp.request("POST", GhHttp.api("/repos/$repo/pulls"), tok(token), json = JSONObject().put("title", title).put("head", head).put("base", base))
        return ok(r).json().str("html_url")
    }
}
