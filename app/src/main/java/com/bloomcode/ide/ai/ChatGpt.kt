package com.bloomcode.ide.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.bloomcode.ide.data.SecretStore
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.net.*
import java.security.*
import java.security.spec.RSAPublicKeySpec
import java.util.UUID

/** The ChatGPT session cannot be used any more. [code] is what OpenAI answered, kept so the screen can say why. */
class SignInRequired(val code: String, val detail: String = "") : Exception("SIGN_IN")

private val reauthCodes = setOf("invalid_grant", "invalid_refresh_token", "token_expired", "refresh_token_expired", "refresh_token_invalidated", "refresh_token_reused")

/** "Sign in with ChatGPT" for open-source local apps: PKCE, loopback callback, Responses API on the user's plan. */
class ChatGpt(private val context: Context, private val store: SecretStore) {
    private val auth = "https://auth.openai.com"
    private val api = "https://api.openai.com/v1"
    private val lock = Mutex()
    private var pasted: CompletableDeferred<Uri>? = null

    fun account(): JSONObject? = store.chatGpt()?.takeIf { it.has("access_token") || it.has("api_key") }

    /** Signs in with a normal OpenAI API key (billed by OpenAI per use). No browser login involved. The key is checked before it is kept. */
    suspend fun useApiKey(key: String) = withContext(Dispatchers.IO) {
        check(key.startsWith("sk-") && key.length > 20) { "That does not look like an OpenAI API key. It starts with sk-." }
        val c = open("$api/models")
        c.setRequestProperty("Authorization", "Bearer $key")
        when (c.responseCode) {
            200 -> store.setChatGpt(JSONObject().put("api_key", key).put("email", "API key"))
            401 -> error("OpenAI rejected this API key. Check it and try again.")
            else -> throw fail(c)
        }
    }
    /** Clears everything, including the app registration, so a bad registration can never trap the next sign-in. */
    fun signOut() = store.setChatGpt(null)
    /** Fallback when Android paused the app and the browser could not reach the callback. */
    fun paste(url: String) { pasted?.complete(Uri.parse(url.trim())) }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.URL_SAFE)
    private fun random() = b64(ByteArray(32).also { SecureRandom().nextBytes(it) })

    private fun hostId(): String {
        val p = context.getSharedPreferences("chatgpt", Context.MODE_PRIVATE)
        return p.getString("host", null) ?: "urn:uuid:${UUID.randomUUID()}".also { p.edit().putString("host", it).apply() }
    }

    /** Thrown when a brand-new registration got a client_id but its first code was refused: OpenAI says to start over with that client_id. */
    private class RetryWith(val client: String) : Exception()

    /**
     * First sign-in registers with dynamic_agent_client. If OpenAI refuses that first code with invalid_grant, its documented recovery
     * is a fresh authorization using the client_id it just issued. Doing that here stops the retry loop users were stuck in.
     */
    suspend fun signIn() {
        try { flow("") } catch (r: RetryWith) { flow(r.client) }
    }

    private suspend fun flow(saved: String) = withContext(Dispatchers.IO) {
        val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val result = CompletableDeferred<Uri>().also { pasted = it }
        val state = random(); val nonce = random(); val verifier = random()
        val redirect = "http://127.0.0.1:${server.localPort}/auth/callback"
        // Start clean: any old saved session is replaced by the result of this attempt.
        store.setChatGpt(null)
        val listener = Thread {
            try {
                while (!result.isCompleted) {
                    val sock = server.accept()
                    Thread {
                        try {
                            sock.use { s ->
                                s.soTimeout = 5000
                                val path = s.getInputStream().bufferedReader().readLine()?.split(" ")?.getOrNull(1) ?: return@use
                                val ok = path.startsWith("/auth/callback") && Uri.parse(path).getQueryParameter("state") == state
                                val body = if (ok) "Done. Return to BloomCode." else "Not found"
                                s.getOutputStream().write("HTTP/1.1 ${if (ok) "200 OK" else "404 Not Found"}\r\nContent-Type: text/plain\r\nConnection: close\r\n\r\n$body".toByteArray())
                                if (ok) result.complete(Uri.parse("http://127.0.0.1$path"))
                            }
                        } catch (_: Exception) { }
                    }.start()
                }
            } catch (_: Exception) { }
        }
        try {
            listener.start()
            val url = Uri.parse("$auth/api/accounts/authorize").buildUpon().apply {
                val q = mutableMapOf(
                    "client_id" to saved.ifEmpty { "dynamic_agent_client" }, "ext_agent_host_id" to hostId(),
                    "response_type" to "code", "redirect_uri" to redirect, "resource" to api,
                    "scope" to "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct",
                    "state" to state, "nonce" to nonce, "code_challenge_method" to "S256",
                    "code_challenge" to b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())),
                )
                if (saved.isEmpty()) q["agent_name_hint"] = "BloomCode"
                q.forEach { (k, v) -> appendQueryParameter(k, v) }
            }.build()
            context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val back = withTimeout(10 * 60_000) { result.await() }
            check(back.getQueryParameter("state") == state) { "That link belongs to a different sign-in attempt." }
            back.getQueryParameter("error")?.let { error("Sign-in was not completed ($it).") }
            val issued = back.getQueryParameter("client_id")
            check(saved.isEmpty() || issued == null || issued == saved) { "OpenAI returned a different app registration." }
            val client = saved.ifEmpty { issued ?: error("Registration was incomplete. Try again.") }
            val t = try {
                token(mapOf("grant_type" to "authorization_code", "client_id" to client, "code" to back.getQueryParameter("code").orEmpty(),
                    "code_verifier" to verifier, "redirect_uri" to redirect, "resource" to api))
            } catch (e: SignInRequired) {
                // Documented recovery: restart authorization once with the client_id OpenAI just issued.
                if (saved.isEmpty() && e.code == "invalid_grant") throw RetryWith(client)
                store.setChatGpt(null)
                val why = e.detail.takeIf { it.isNotBlank() && !it.startsWith("Request failed") }?.let { ": $it" }.orEmpty()
                throw IllegalStateException("OpenAI refused this sign-in (${e.code}$why). Tap Continue with ChatGPT to try again.")
            }
            val claims = verify(t.getString("id_token"), client, nonce)
            check("chatgpt.tokens.use.direct" in t.optString("scope")) { "Plan usage was not allowed. Sign in again and allow it." }
            save(t, JSONObject().put("client_id", client).put("email", claims.optString("email")))
        } finally { server.close(); pasted = null }
    }

    private fun save(t: JSONObject, record: JSONObject) {
        for (k in listOf("access_token", "refresh_token")) if (t.has(k)) record.put(k, t.getString(k))
        record.put("expires_at", System.currentTimeMillis() + t.optLong("expires_in", 3600) * 1000)
        store.setChatGpt(record)
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 20_000; readTimeout = 180_000 }

    private fun fail(c: HttpURLConnection): Exception {
        val body = c.errorStream?.bufferedReader()?.readText().orEmpty()
        val j = runCatching { JSONObject(body) }.getOrNull()
        val e = j?.optJSONObject("error")
        val code = e?.optString("code").orEmpty().ifEmpty { j?.optString("error").orEmpty() }
        val message = e?.optString("message").orEmpty().ifEmpty { j?.optString("error_description").orEmpty() }
            .ifEmpty { j?.optString("detail").orEmpty() }.ifEmpty { "Request failed (${c.responseCode})" }
        return explain(code, message, c.responseCode)
    }

    private fun explain(code: String, message: String, http: Int = 0): Exception = when {
        code == "subscription_sharing_usage_limit_exceeded" -> IllegalStateException("Usage limit reached. Check chatgpt.com/settings/usage.")
        code == "subscription_sharing_user_not_eligible" -> IllegalStateException("ChatGPT plan usage is not available for this account.")
        code in reauthCodes || http == 401 -> SignInRequired(code.ifEmpty { "http_$http" }, message)
        else -> IllegalStateException(message)
    }

    private fun token(form: Map<String, String>): JSONObject {
        val c = open("$auth/api/accounts/oauth/token")
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.outputStream.use { o -> o.write(form.entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }.toByteArray()) }
        if (c.responseCode !in 200..299) throw fail(c)
        return JSONObject(c.inputStream.bufferedReader().readText())
    }

    private fun verify(jwt: String, client: String, nonce: String): JSONObject {
        val p = jwt.split(".")
        val header = JSONObject(String(unb64(p[0])))
        val claims = JSONObject(String(unb64(p[1])))
        val config = JSONObject(open("$auth/.well-known/openid-configuration").inputStream.bufferedReader().readText())
        val keys = JSONObject(open(config.getString("jwks_uri")).inputStream.bufferedReader().readText()).getJSONArray("keys")
        val key = (0 until keys.length()).map { keys.getJSONObject(it) }.first { it.optString("kid") == header.optString("kid") }
        val public = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(BigInteger(1, unb64(key.getString("n"))), BigInteger(1, unb64(key.getString("e")))))
        val valid = header.optString("alg") == "RS256" && Signature.getInstance("SHA256withRSA").run { initVerify(public); update("${p[0]}.${p[1]}".toByteArray()); verify(unb64(p[2])) }
        val audience = claims.opt("aud").let { if (it is JSONArray) (0 until it.length()).any { i -> it.getString(i) == client } else it == client }
        check(valid && audience && claims.optString("iss") == auth && claims.optString("nonce") == nonce && claims.optLong("exp") * 1000 > System.currentTimeMillis()) { "Could not verify the sign-in." }
        return claims
    }

    private suspend fun access(): String = lock.withLock {
        val a = account() ?: throw SignInRequired("no_session")
        a.optString("api_key").takeIf { it.isNotEmpty() }?.let { return@withLock it }
        if (a.optLong("expires_at") > System.currentTimeMillis() + 60_000) return@withLock a.getString("access_token")
        // NonCancellable: refresh tokens rotate, so the new one must be saved once requested.
        withContext(NonCancellable) {
            save(token(mapOf("grant_type" to "refresh_token", "client_id" to a.getString("client_id"), "refresh_token" to a.getString("refresh_token"), "resource" to api)), a)
            a.getString("access_token")
        }
    }

    /** (slug, display name) pairs for this account. */
    suspend fun models(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val c = open("$api/models")
        c.setRequestProperty("Authorization", "Bearer ${access()}")
        if (c.responseCode != 200) throw fail(c)
        val body = JSONObject(c.inputStream.bufferedReader().readText())
        if (body.has("data")) {
            // API-key accounts: keep chat-capable text models only.
            val skip = Regex("audio|realtime|live|voice|healthcare|medical|clinical|image|tts|transcribe|embedding|moderation|search|whisper|dall|instruct|codex-mini|computer")
            val ids = body.getJSONArray("data")
            return@withContext (0 until ids.length()).map { ids.getJSONObject(it).getString("id") }
                .filter { Regex("^(gpt-|o\\d|chatgpt-)").containsMatchIn(it) && !skip.containsMatchIn(it) }
                .sortedDescending().map { it to it }
        }
        val list = body.getJSONArray("models")
        (0 until list.length()).map { list.getJSONObject(it) }.filter { it.optString("visibility") == "list" }
            .map { it.getString("slug") to it.optString("display_name", it.getString("slug")) }
    }

    @OptIn(InternalCoroutinesApi::class)
    /** Streams one reply; returns only after response.completed. */
    suspend fun respond(model: String, instructions: String, input: JSONArray, onText: (String) -> Unit): String = withContext(Dispatchers.IO) {
        val c = open("$api/responses")
        c.doOutput = true
        c.setRequestProperty("Authorization", "Bearer ${access()}")
        c.setRequestProperty("Content-Type", "application/json")
        val stop = coroutineContext.job.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { if (it != null) c.disconnect() }
        try {
            c.outputStream.use { it.write(JSONObject().put("model", model).put("instructions", instructions).put("input", input).put("store", false).put("stream", true).toString().toByteArray()) }
            if (c.responseCode != 200) throw fail(c)
            val out = StringBuilder()
            var done = false
            c.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    ensureActive()
                    if (!line.startsWith("data:")) continue
                    val e = runCatching { JSONObject(line.substring(5).trim()) }.getOrNull() ?: continue
                    when (e.optString("type")) {
                        "response.output_text.delta" -> { out.append(e.optString("delta")); onText(out.toString()) }
                        "response.completed" -> { done = true; break }
                        "response.failed", "response.incomplete", "error" -> {
                            val x = e.optJSONObject("response")?.optJSONObject("error") ?: e.optJSONObject("error") ?: e
                            throw explain(x.optString("code"), x.optString("message", "The reply was cut off."))
                        }
                    }
                }
            }
            check(done) { "The connection dropped before the reply finished." }
            out.toString()
        } finally { stop.dispose(); c.disconnect() }
    }
}
