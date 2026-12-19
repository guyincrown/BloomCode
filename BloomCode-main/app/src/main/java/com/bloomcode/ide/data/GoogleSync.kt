package com.bloomcode.ide.data

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.bloomcode.ide.BuildConfig
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

class GoogleUser(val email: String, val name: String)

/** Result of asking Google for Drive access: either a token, or a consent screen the UI must show first. */
sealed class DriveAuth {
    class Token(val value: String) : DriveAuth()
    class NeedsConsent(val intent: PendingIntent) : DriveAuth()
}

class GoogleException(message: String) : Exception(message)

/** Google sign-in (Credential Manager) + Drive appDataFolder backup (REST). No client secret is used anywhere. */
object GoogleSync {
    const val SCOPE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
    private const val FILE_NAME = "bloomcode-backup.zip"
    val available: Boolean get() = BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    suspend fun signIn(activity: Activity): GoogleUser {
        if (!available) throw GoogleException("Google sign-in is not configured in this build.")
        val request = GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()).build()
        try {
            val result = CredentialManager.create(activity).getCredential(activity, request)
            val cred = result.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val g = GoogleIdTokenCredential.createFrom(cred.data)
                return GoogleUser(g.id, g.displayName ?: g.id.substringBefore('@'))
            }
            throw GoogleException("Google returned an unexpected sign-in result.")
        } catch (e: GetCredentialCancellationException) {
            throw GoogleException("Sign-in cancelled.")
        } catch (e: NoCredentialException) {
            throw GoogleException("No Google account found on this phone. Add one in Android Settings, then try again.")
        } catch (e: GetCredentialException) {
            throw GoogleException(friendly(e.message, e.type))
        }
    }

    /** Silent when the user already granted Drive access; otherwise returns the consent screen to launch. */
    suspend fun authorize(ctx: Context): DriveAuth {
        try {
            val req = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE_APPDATA))).build()
            val res = Identity.getAuthorizationClient(ctx).authorize(req).await()
            val pi = res.pendingIntent
            if (res.hasResolution() && pi != null) return DriveAuth.NeedsConsent(pi)
            val token = res.accessToken ?: throw GoogleException("Google did not return a Drive access token.")
            return DriveAuth.Token(token)
        } catch (e: ApiException) {
            throw GoogleException(friendly(e.message, "code ${e.statusCode}", e.statusCode))
        }
    }

    private fun friendly(msg: String?, type: String?, code: Int = 0): String {
        val m = (msg ?: "") + " " + (type ?: "")
        return when {
            code == 10 || m.contains("10:") || m.contains("DEVELOPER_ERROR", true) ->
                "Google sign-in only works in the signed release build (error 10: this build's signing key is not registered with Google). Debug builds cannot sign in."
            m.contains("access_denied", true) || m.contains("not authorized", true) || m.contains("testing", true) || code == 12501 ->
                "This Google account is not allowed yet. While the app is in Testing mode, only accounts added as test users in Google Cloud can sign in."
            m.contains("network", true) || code == 7 -> "No internet connection. Try again when you are online."
            else -> "Google sign-in failed (${type ?: "unknown"}). ${msg ?: ""}".trim()
        }
    }

    // ---- Drive appDataFolder --------------------------------------------------------------------------------

    class RemoteBackup(val id: String, val modifiedTime: String)

    private fun open(url: String, token: String, method: String = "GET"): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 20_000; readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
        }

    private fun check(c: HttpURLConnection) {
        if (c.responseCode in 200..299) return
        val body = try { c.errorStream?.bufferedReader()?.readText().orEmpty() } catch (_: Exception) { "" }
        val reason = try { JSONObject(body).getJSONObject("error").optString("message") } catch (_: Exception) { "" }
        throw GoogleException(when (c.responseCode) {
            401 -> "Google access expired. Tap sign in again."
            403 -> "Google Drive refused access. Check that Drive API is enabled and the drive.appdata permission was granted. $reason".trim()
            else -> "Drive error ${c.responseCode}. $reason".trim()
        })
    }

    suspend fun latest(token: String): RemoteBackup? = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode("name='$FILE_NAME'", "UTF-8")
        val c = open("https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=$q&orderBy=modifiedTime%20desc&pageSize=1&fields=files(id,modifiedTime)", token)
        try { check(c); val a = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("files")
            if (a.length() == 0) null else a.getJSONObject(0).let { RemoteBackup(it.getString("id"), it.getString("modifiedTime")) } } finally { c.disconnect() }
    }

    suspend fun upload(token: String, zip: ByteArray): RemoteBackup = withContext(Dispatchers.IO) {
        val existing = latest(token)
        if (existing != null) {
            val c = open("https://www.googleapis.com/upload/drive/v3/files/${existing.id}?uploadType=media&fields=id,modifiedTime", token, "POST")
            c.setRequestProperty("X-HTTP-Method-Override", "PATCH"); c.setRequestProperty("Content-Type", "application/zip"); c.doOutput = true
            try { c.outputStream.use { it.write(zip) }; check(c)
                JSONObject(c.inputStream.bufferedReader().readText()).let { RemoteBackup(it.getString("id"), it.getString("modifiedTime")) } } finally { c.disconnect() }
        } else {
            val boundary = "bloom" + UUID.randomUUID().toString().replace("-", "")
            val meta = JSONObject().put("name", FILE_NAME).put("parents", org.json.JSONArray().put("appDataFolder")).toString()
            val body = ByteArrayOutputStream()
            body.write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$boundary\r\nContent-Type: application/zip\r\n\r\n".toByteArray())
            body.write(zip); body.write("\r\n--$boundary--".toByteArray())
            val c = open("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,modifiedTime", token, "POST")
            c.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary"); c.doOutput = true
            try { c.outputStream.use { it.write(body.toByteArray()) }; check(c)
                JSONObject(c.inputStream.bufferedReader().readText()).let { RemoteBackup(it.getString("id"), it.getString("modifiedTime")) } } finally { c.disconnect() }
        }
    }

    suspend fun download(token: String, id: String): ByteArray = withContext(Dispatchers.IO) {
        val c = open("https://www.googleapis.com/drive/v3/files/$id?alt=media", token)
        try { check(c); c.inputStream.readBytes() } finally { c.disconnect() }
    }
}
