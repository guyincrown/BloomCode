package com.bloomcode.ide.hub

import com.bloomcode.ide.core.Redactor
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.util.zip.ZipInputStream

internal fun JSONObject.jstr(k: String): String = if (isNull(k)) "" else optString(k)

class Run(
    val id: Long, val name: String, val status: String, val conclusion: String, val branch: String,
    val sha: String, val event: String, val createdAt: String, val url: String,
) {
    val completed get() = status == "completed"
    val failed get() = completed && conclusion in setOf("failure", "timed_out", "startup_failure")
    val passed get() = completed && conclusion == "success"
}
class StepInfo(val name: String, val status: String, val conclusion: String)
class ActionJob(val id: Long, val name: String, val status: String, val conclusion: String, val steps: List<StepInfo>) {
    val completed get() = status == "completed"
    val failedSteps get() = steps.filter { it.conclusion == "failure" }.map { it.name }
}

/** GitHub Actions REST calls. All blocking: call from a background thread. */
object GhActions {
    private const val MAX_LOG_CHARS = 2_000_000
    private val stamp = Regex("(?m)^\\d{4}-\\d{2}-\\d{2}T[\\d:.]+Z ")

    private fun parse(o: JSONObject) = Run(
        o.getLong("id"),
        o.jstr("name").ifEmpty { o.jstr("display_title") }.ifEmpty { "Workflow" },
        o.jstr("status"), o.jstr("conclusion"), o.jstr("head_branch"), o.jstr("head_sha"),
        o.jstr("event"), o.jstr("created_at"), o.jstr("html_url"),
    )

    fun runs(token: String?, repo: String, perPage: Int = 25, branch: String? = null): List<Run> {
        val b = if (branch.isNullOrEmpty()) "" else "&branch=" + URLEncoder.encode(branch, "UTF-8")
        val arr = GhHttp.ok(GhHttp.request("GET", GhHttp.api("/repos/$repo/actions/runs?per_page=$perPage$b"), GhHttp.tok(token))).json().optJSONArray("workflow_runs")
            ?: return emptyList()
        return (0 until arr.length()).map { parse(arr.getJSONObject(it)) }
    }

    fun run(token: String?, repo: String, runId: Long): Run =
        parse(GhHttp.ok(GhHttp.request("GET", GhHttp.api("/repos/$repo/actions/runs/$runId"), GhHttp.tok(token))).json())

    fun latest(token: String?, repo: String): Run? = runs(token, repo, 1).firstOrNull()

    fun jobs(token: String?, repo: String, runId: Long): List<ActionJob> {
        val arr = GhHttp.ok(GhHttp.request("GET", GhHttp.api("/repos/$repo/actions/runs/$runId/jobs?per_page=100"), GhHttp.tok(token))).json().optJSONArray("jobs")
            ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val st = o.optJSONArray("steps")
            val steps = if (st == null) emptyList() else (0 until st.length()).map { j ->
                val s = st.getJSONObject(j); StepInfo(s.jstr("name"), s.jstr("status"), s.jstr("conclusion"))
            }
            ActionJob(o.getLong("id"), o.jstr("name"), o.jstr("status"), o.jstr("conclusion"), steps)
        }
    }

    fun rerunFailed(token: String?, repo: String, runId: Long) {
        GhHttp.ok(GhHttp.request("POST", GhHttp.api("/repos/$repo/actions/runs/$runId/rerun-failed-jobs"), GhHttp.tok(token)))
    }

    fun cancel(token: String?, repo: String, runId: Long) {
        GhHttp.ok(GhHttp.request("POST", GhHttp.api("/repos/$repo/actions/runs/$runId/cancel"), GhHttp.tok(token)))
    }

    /**
     * Fetches the raw bytes behind a log endpoint. GitHub normally answers with a 302 to a short-lived pre-signed storage URL
     * (fetched with NO token), but a job that is still running can be answered with the text directly (200). The signed URL can
     * also expire or hiccup, so a failed download asks GitHub for a fresh one once. [lenient] turns "no log yet" into empty bytes.
     */
    private fun fetchLog(token: String?, path: String, lenient: Boolean): ByteArray {
        var lastError: GhException? = null
        repeat(2) { attempt ->
            val r = GhHttp.request("GET", GhHttp.api(path), GhHttp.tok(token), accept = "application/vnd.github+json, text/plain, */*", followRedirects = false)
            val loc = r.headers["location"]
            when {
                r.code in 300..399 && !loc.isNullOrEmpty() -> try {
                    return GhHttp.download(loc)
                } catch (e: GhException) {
                    // Expired or rejected signature, or a storage hiccup: ask for a new link and try again.
                    if (e.code in setOf(-1, 403, 408, 429, 500, 502, 503, 504) && attempt == 0) lastError = e else throw e
                }
                r.code == 200 -> return r.body.toByteArray(Charsets.UTF_8)
                r.code == 404 || r.code == 410 || r.code == 204 -> {
                    if (lenient) return ByteArray(0)
                    throw GhException("Logs are not available. GitHub deletes them after 90 days, and a run that has not started has none yet.", r.code)
                }
                else -> throw GhHttp.failure(r)
            }
            Unit
        }
        throw lastError ?: GhException("Could not load the log.")
    }

    private fun tidy(text: String): String {
        val t = if (text.length > MAX_LOG_CHARS) "… (earlier lines cut)\n" + text.takeLast(MAX_LOG_CHARS) else text
        return Redactor.redact(stamp.replace(t, ""))
    }

    /** Plain-text log of one job. */
    fun jobLog(token: String?, repo: String, jobId: Long, lenient: Boolean = false): String {
        val bytes = fetchLog(token, "/repos/$repo/actions/jobs/$jobId/logs", lenient)
        return tidy(String(bytes, Charsets.UTF_8))
    }

    /** The whole run: GitHub returns a zip with one text file per job at the top level (folders hold per-step copies). */
    fun runLog(token: String?, repo: String, runId: Long): String {
        val bytes = fetchLog(token, "/repos/$repo/actions/runs/$runId/logs", false)
        val parts = ArrayList<Pair<String, String>>()
        var budget = 30_000_000
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory || e.name.contains('/')) continue
                val buf = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(16_384)
                while (true) {
                    val n = z.read(chunk); if (n < 0) break
                    budget -= n
                    if (budget < 0) throw GhException("The log archive is too large to open here.")
                    buf.write(chunk, 0, n)
                }
                parts += e.name to String(buf.toByteArray(), Charsets.UTF_8)
            }
        }
        if (parts.isEmpty()) throw GhException("The log archive was empty.")
        val joined = parts.sortedBy { it.first }.joinToString("\n") { "===== ${it.first.removeSuffix(".txt")} =====\n${it.second}" }
        return tidy(joined)
    }
}
