package com.bloomcode.ide.hub

import android.util.Base64
import org.json.JSONObject
import java.net.URLEncoder

class SearchHit(val repo: String, val path: String, val snippet: String, val term: String)

/** Releases, Actions secrets, code search, issues and small repo lookups. Blocking: call from a background thread. */
object GhMisc {
    private fun enc(path: String) = path.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    /** Accepts https://github.com/o/r(.git), git@github.com:o/r.git and similar. Returns "o/r" or null. */
    fun parseRemote(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val m = Regex("github\\.com[:/]+([^/\\s]+)/([^/\\s]+?)(?:\\.git)?/?$").find(url.trim()) ?: return null
        return m.groupValues[1] + "/" + m.groupValues[2]
    }

    fun repoInfo(token: String?, fullName: String): Repo {
        val o = GhHttp.ok(GhHttp.request("GET", GhHttp.api("/repos/$fullName"), GhHttp.tok(token))).json()
        return Repo(o.getString("full_name"), o.optBoolean("private"), o.jstr("default_branch").ifEmpty { "main" }, o.jstr("pushed_at"), o.jstr("description"))
    }

    /** Blob sha of [path] on [ref], or null when it does not exist (or is a folder). */
    fun fileSha(token: String?, repo: String, path: String, ref: String): String? {
        val r = GhHttp.request("GET", GhHttp.api("/repos/$repo/contents/${enc(path)}?ref=${URLEncoder.encode(ref, "UTF-8")}"), GhHttp.tok(token))
        if (r.code == 404) return null
        GhHttp.ok(r)
        return try { JSONObject(r.body).optString("sha").ifEmpty { null } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
    }

    // ---- releases ----
    fun createRelease(token: String?, repo: String, tag: String, name: String, notes: String, autoNotes: Boolean, prerelease: Boolean, target: String): String {
        val body = JSONObject().put("tag_name", tag).put("target_commitish", target).put("name", name.ifBlank { tag })
            .put("prerelease", prerelease).put("draft", false).put("generate_release_notes", autoNotes)
        if (notes.isNotBlank()) body.put("body", notes)
        val r = GhHttp.request("POST", GhHttp.api("/repos/$repo/releases"), GhHttp.tok(token), json = body)
        if (r.code == 422) {
            val msg = r.json().jstr("message")
            throw GhException("GitHub could not create the release" + (if (msg.isNotEmpty()) ": $msg" else "") + ". A release or tag with this name may already exist.", 422)
        }
        return GhHttp.ok(r).json().jstr("html_url")
    }

    // ---- Actions secrets ----
    private val secretName = Regex("^[A-Za-z_][A-Za-z0-9_]*$")

    fun listSecrets(token: String?, repo: String): List<String> {
        val arr = GhHttp.ok(GhHttp.request("GET", GhHttp.api("/repos/$repo/actions/secrets?per_page=100"), GhHttp.tok(token))).json().optJSONArray("secrets") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it).getString("name") }.sorted()
    }

    /** Encrypts [value] with the repository public key (libsodium sealed box) and uploads it. The value is never stored or logged. */
    fun putSecret(token: String?, repo: String, name: String, value: String) {
        if (!secretName.matches(name) || name.startsWith("GITHUB_", true)) throw GhException("Secret names use letters, numbers and _, cannot start with a number, and cannot start with GITHUB_.")
        if (value.isEmpty()) throw GhException("Enter a value for the secret.")
        val t = GhHttp.tok(token)
        val pk = GhHttp.ok(GhHttp.request("GET", GhHttp.api("/repos/$repo/actions/secrets/public-key"), t)).json()
        val keyId = pk.getString("key_id")
        val key = Base64.decode(pk.getString("key"), Base64.DEFAULT)
        val sealed = SecretSeal.seal(value.toByteArray(Charsets.UTF_8), key)
        val body = JSONObject().put("encrypted_value", Base64.encodeToString(sealed, Base64.NO_WRAP)).put("key_id", keyId)
        GhHttp.ok(GhHttp.request("PUT", GhHttp.api("/repos/$repo/actions/secrets/$name"), t, json = body))
    }

    fun deleteSecret(token: String?, repo: String, name: String) {
        GhHttp.ok(GhHttp.request("DELETE", GhHttp.api("/repos/$repo/actions/secrets/${URLEncoder.encode(name, "UTF-8")}"), GhHttp.tok(token)))
    }

    // ---- search ----
    fun searchCode(token: String?, login: String?, term: String): List<SearchHit> {
        if (term.isBlank()) return emptyList()
        val q = URLEncoder.encode(term.trim() + (if (login.isNullOrEmpty()) "" else " user:$login"), "UTF-8")
        val r = GhHttp.request("GET", GhHttp.api("/search/code?q=$q&per_page=30"), GhHttp.tok(token), accept = "application/vnd.github.text-match+json")
        if (r.code == 403 || r.code == 429) throw GhException("GitHub code search is limited to about 10 searches a minute. Wait a moment and try again.", r.code)
        if (r.code == 422) throw GhException("GitHub could not understand that search. Try simpler words.", 422)
        val items = GhHttp.ok(r).json().optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).map { i ->
            val o = items.getJSONObject(i)
            val tm = o.optJSONArray("text_matches")?.optJSONObject(0)?.jstr("fragment").orEmpty()
            SearchHit(o.getJSONObject("repository").getString("full_name"), o.getString("path"), tm.replace(Regex("\\s+"), " ").trim().take(160), term.trim())
        }
    }

    // ---- issues ----
    /** Returns the issue's web address. */
    fun createIssue(token: String?, repo: String, title: String, body: String): String {
        val r = GhHttp.request("POST", GhHttp.api("/repos/$repo/issues"), GhHttp.tok(token), json = JSONObject().put("title", title).put("body", body))
        if (r.code == 410) throw GhException("Issues are turned off for this repository.", 410)
        return GhHttp.ok(r).json().jstr("html_url")
    }
}
