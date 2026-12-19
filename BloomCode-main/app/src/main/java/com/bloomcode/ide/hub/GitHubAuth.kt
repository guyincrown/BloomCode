package com.bloomcode.ide.hub

import android.os.SystemClock
import com.bloomcode.ide.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class DeviceCode(val deviceCode: String, val userCode: String, val verificationUri: String, val expiresIn: Int, val interval: Int)

/** GitHub OAuth Device Flow. Only the public client id is used; there is no client secret in the app. */
object GitHubAuth {
    const val SCOPES = "repo workflow read:user"
    private const val DEVICE_URL = "https://github.com/login/device/code"
    private const val TOKEN_URL = "https://github.com/login/oauth/access_token"

    fun requestCode(): DeviceCode {
        val r = GhHttp.request("POST", DEVICE_URL, form = mapOf("client_id" to BuildConfig.GITHUB_CLIENT_ID, "scope" to SCOPES), accept = "application/json")
        val j = r.json()
        if (!r.ok || j.optString("device_code").isEmpty()) {
            val why = j.optString("error_description").ifEmpty { j.optString("error") }
            throw GhException("Could not start GitHub sign-in" + (if (why.isNotEmpty()) ": $why" else " (HTTP ${r.code})") + ". Check that Device Flow is enabled for the OAuth App.", r.code)
        }
        return DeviceCode(j.getString("device_code"), j.getString("user_code"), j.optString("verification_uri", "https://github.com/login/device"), j.optInt("expires_in", 900), j.optInt("interval", 5).coerceAtLeast(5))
    }

    /** Polls until the user approves. Respects `interval` and `slow_down`. Cancel by cancelling the coroutine. */
    suspend fun awaitToken(dc: DeviceCode): String {
        var interval = dc.interval
        val deadline = SystemClock.elapsedRealtime() + dc.expiresIn * 1000L
        var netFailures = 0
        while (true) {
            delay(interval * 1000L)
            if (SystemClock.elapsedRealtime() > deadline) throw GhException("The code expired. Start the sign-in again.")
            val r = try {
                withContext(Dispatchers.IO) {
                    GhHttp.request("POST", TOKEN_URL, accept = "application/json", form = mapOf(
                        "client_id" to BuildConfig.GITHUB_CLIENT_ID, "device_code" to dc.deviceCode,
                        "grant_type" to "urn:ietf:params:oauth:grant-type:device_code"))
                }
            } catch (e: GhException) {
                if (++netFailures >= 4) throw e
                continue // brief network drop: keep waiting
            }
            netFailures = 0
            val j = r.json()
            val token = j.optString("access_token")
            if (token.isNotEmpty()) return token
            when (val err = j.optString("error")) {
                "authorization_pending" -> {}
                "slow_down" -> interval = j.optInt("interval", interval + 5).coerceAtLeast(interval + 5)
                "expired_token" -> throw GhException("The code expired. Start the sign-in again.")
                "access_denied" -> throw GhException("Sign-in was cancelled on GitHub.")
                else -> throw GhException("GitHub sign-in failed" + (if (err.isNotEmpty()) " ($err)" else " (HTTP ${r.code})") + ".")
            }
        }
    }

    /** Commit name and private no-reply email of the account behind [token]. */
    fun fetchIdentity(token: String): Pair<String, String> {
        val r = GhHttp.request("GET", GhHttp.api("/user"), token)
        if (!r.ok) throw GhHttp.failure(r)
        val j = r.json()
        val login = j.getString("login")
        val name = if (j.isNull("name")) login else j.optString("name").ifBlank { login }
        return name to "${j.getLong("id")}+$login@users.noreply.github.com"
    }

    /** Returns the login name for [token], or throws if GitHub rejects it. */
    fun fetchLogin(token: String): String {
        val r = GhHttp.request("GET", GhHttp.api("/user"), token)
        if (!r.ok) throw GhHttp.failure(r)
        return r.json().optString("login").ifEmpty { throw GhException("GitHub did not return a user name.") }
    }
}
