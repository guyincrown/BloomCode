package com.bloomcode.ide.hub

import org.json.JSONObject

class PagesInfo(
    val enabled: Boolean, val url: String, val status: String, val cname: String,
    val httpsEnforced: Boolean, val branch: String, val path: String, val certState: String,
)
class PagesBuild(val status: String, val error: String, val updatedAt: String)

/** GitHub Pages REST calls. Blocking: call from a background thread. */
object GhPages {
    private val none = PagesInfo(false, "", "", "", false, "", "", "")

    fun get(token: String?, repo: String): PagesInfo {
        val r = GhHttp.request("GET", GhHttp.api("/repos/$repo/pages"), GhHttp.tok(token))
        if (r.code == 404) return none
        val j = GhHttp.ok(r).json()
        val src = j.optJSONObject("source")
        return PagesInfo(
            true, j.jstr("html_url"), j.jstr("status"), j.jstr("cname"), j.optBoolean("https_enforced"),
            src?.jstr("branch").orEmpty(), src?.jstr("path").orEmpty(), j.optJSONObject("https_certificate")?.jstr("state").orEmpty(),
        )
    }

    fun latestBuild(token: String?, repo: String): PagesBuild? {
        val r = GhHttp.request("GET", GhHttp.api("/repos/$repo/pages/builds/latest"), GhHttp.tok(token))
        if (r.code == 404) return null
        val j = GhHttp.ok(r).json()
        return PagesBuild(j.jstr("status"), j.optJSONObject("error")?.jstr("message").orEmpty(), j.jstr("updated_at"))
    }

    fun enable(token: String?, repo: String, branch: String, path: String) {
        val body = JSONObject().put("source", JSONObject().put("branch", branch).put("path", path))
        val r = GhHttp.request("POST", GhHttp.api("/repos/$repo/pages"), GhHttp.tok(token), json = body)
        if (r.code == 409) throw GhException("Pages is already enabled for this repository.", 409)
        GhHttp.ok(r)
    }

    /** [cname] null or empty removes the custom domain. */
    fun setCname(token: String?, repo: String, cname: String?) {
        val body = JSONObject().put("cname", if (cname.isNullOrBlank()) JSONObject.NULL else cname.trim())
        GhHttp.ok(GhHttp.request("PUT", GhHttp.api("/repos/$repo/pages"), GhHttp.tok(token), json = body))
    }

    fun setHttps(token: String?, repo: String, enforce: Boolean) {
        GhHttp.ok(GhHttp.request("PUT", GhHttp.api("/repos/$repo/pages"), GhHttp.tok(token), json = JSONObject().put("https_enforced", enforce)))
    }

    fun disable(token: String?, repo: String) {
        GhHttp.ok(GhHttp.request("DELETE", GhHttp.api("/repos/$repo/pages"), GhHttp.tok(token)))
    }
}
