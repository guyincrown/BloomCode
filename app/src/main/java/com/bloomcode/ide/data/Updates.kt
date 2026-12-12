package com.bloomcode.ide.data

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** The newest published release, as read from GitHub Releases. */
data class UpdateInfo(val version: String, val notes: String, val apkUrl: String?, val pageUrl: String, val sizeBytes: Long)

object Updates {
    const val REPO = "guyincrown/BloomCode"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val DOWNLOAD_PREFIX = "https://github.com/$REPO/releases/download/"

    /** "v1.2.3" -> [1, 2, 3]; null when the tag is not a plain version number. */
    fun parseVersion(v: String): List<Int>? {
        val core = v.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        val parts = core.split('.')
        if (parts.isEmpty() || parts.size > 4) return null
        return parts.map { it.toIntOrNull() ?: return null }
    }

    fun isNewer(remote: String, local: String): Boolean {
        val r = parseVersion(remote) ?: return false
        val l = parseVersion(local) ?: return false
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }; val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    fun parseRelease(json: String): UpdateInfo? {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val tag = o.optString("tag_name").ifEmpty { return null }
        if (parseVersion(tag) == null) return null
        var apk: String? = null; var size = 0L
        val assets = o.optJSONArray("assets")
        if (assets != null) for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val url = a.optString("browser_download_url")
            // Only ever offer an APK that lives in this repository's own releases.
            if (a.optString("name").endsWith(".apk", true) && url.startsWith(DOWNLOAD_PREFIX)) { apk = url; size = a.optLong("size"); break }
        }
        return UpdateInfo(tag.removePrefix("v").removePrefix("V"), o.optString("body").trim(), apk, o.optString("html_url").ifEmpty { "https://github.com/$REPO/releases" }, size)
    }

    /** Blocking network call: run on Dispatchers.IO. Throws [IOException] when GitHub cannot be reached. */
    fun fetchLatest(): UpdateInfo? {
        val c = URL(API).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "BloomCode-Android")
            if (c.responseCode == 404) return null // no release published yet
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            return parseRelease(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }
}
