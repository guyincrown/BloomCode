package com.bloomcode.ide.hub

import com.bloomcode.ide.core.Redactor
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

class HttpResult(val code: Int, val body: String, val headers: Map<String, String>) {
    val ok get() = code in 200..299
    fun json(): JSONObject = try { JSONObject(body) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { JSONObject() }
}

/** A failure with a message that is safe and friendly to show to the user. [code] is the HTTP status, or -1 for network errors. */
open class GhException(message: String, val code: Int = -1) : Exception(message)

/** There is no network route to GitHub. Remote commits that fail with this are queued and sent later. */
class OfflineException : GhException("No internet connection.")

/** Minimal HttpURLConnection wrapper for the GitHub REST API. Call only from a background thread. */
object GhHttp {
    private const val API = "https://api.github.com"

    /** Set when GitHub answered 401 to a request. The Hub then re-checks the saved token and signs out when it is really dead. */
    @Volatile var tokenRejected = false

    fun api(path: String) = if (path.startsWith("http")) path else API + path

    fun request(
        method: String, url: String, token: String? = null, json: JSONObject? = null, form: Map<String, String>? = null,
        accept: String = "application/vnd.github+json", followRedirects: Boolean = true,
    ): HttpResult {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = followRedirects
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "BloomCode-Android")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                // Never attach the token to a request the caller did not build for api.github.com / github.com.
                if (!token.isNullOrEmpty()) setRequestProperty("Authorization", "Bearer $token")
            }
            val payload: ByteArray? = when {
                json != null -> { conn.setRequestProperty("Content-Type", "application/json"); json.toString().toByteArray(Charsets.UTF_8) }
                form != null -> {
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    form.entries.joinToString("&") { URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8") }.toByteArray(Charsets.UTF_8)
                }
                else -> null
            }
            if (payload != null) { conn.doOutput = true; conn.outputStream.use { it.write(payload) } }
            val code = conn.responseCode
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val headers = HashMap<String, String>()
            for ((k, v) in conn.headerFields) if (k != null && !v.isNullOrEmpty()) headers[k.lowercase()] = v.last()
            return HttpResult(code, body, headers)
        } catch (e: IOException) { throw mapNetwork(e)
        } finally { conn?.disconnect() }
    }

    private fun mapNetwork(e: IOException): GhException = when (e) {
        is UnknownHostException, is ConnectException -> OfflineException()
        is SocketTimeoutException -> GhException("GitHub took too long to answer. Try again.")
        else -> GhException("Network problem: " + Redactor.redact(e.message ?: "unknown error"))
    }

    /**
     * Downloads [url] WITHOUT any Authorization header. Used for the log archive: GitHub answers the logs endpoint with a
     * redirect to a pre-signed storage URL, and the token must never be sent to that other host.
     */
    fun download(url: String, maxBytes: Int = 30_000_000): ByteArray {
        if (!url.startsWith("https://")) throw GhException("Refused to download from a non-HTTPS address.")
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 60_000; instanceFollowRedirects = true
                setRequestProperty("User-Agent", "BloomCode-Android")
                setRequestProperty("Accept", "*/*")
            }
            val code = conn.responseCode
            if (code !in 200..299) throw GhException(
                if (code == 403) "The log link expired (HTTP 403)." else "Could not download the log (HTTP $code).", code)
            val out = ByteArrayOutputStream()
            conn.inputStream.use { ins ->
                val buf = ByteArray(16_384); var total = 0
                while (true) {
                    val n = ins.read(buf); if (n < 0) break
                    total += n
                    if (total > maxBytes) throw GhException("The log is too large to open here.")
                    out.write(buf, 0, n)
                }
            }
            return out.toByteArray()
        } catch (e: IOException) { throw mapNetwork(e)
        } finally { conn?.disconnect() }
    }

    /** Throws the friendly exception for a failed response, otherwise returns it. */
    fun ok(r: HttpResult): HttpResult { if (!r.ok) throw failure(r); return r }
    fun tok(token: String?): String = token ?: throw GhException("Sign in to GitHub first (Hub > GitHub).", 401)

    /** Turns any exception into a short message that is safe to display. */
    fun friendly(e: Throwable): String = Redactor.redact(e.message?.takeIf { it.isNotBlank() } ?: "Something went wrong.")

    /** Maps a failed API response to a friendly exception. */
    fun failure(r: HttpResult): GhException {
        val msg = r.json().optString("message")
        return when (r.code) {
            401 -> { tokenRejected = true; GhException("GitHub rejected the login. Sign in again (Hub > GitHub).", 401) }
            403, 429 -> if (r.headers["x-ratelimit-remaining"] == "0") GhException("GitHub rate limit reached. Try again later.", r.code)
                        else GhException("GitHub refused this action" + (if (msg.isNotEmpty()) ": $msg" else "") + ". The token may lack a permission.", r.code)
            404 -> GhException("Not found on GitHub (or the token cannot see it).", 404)
            else -> GhException("GitHub error ${r.code}" + (if (msg.isNotEmpty()) ": $msg" else "") + ".", r.code)
        }
    }
}
