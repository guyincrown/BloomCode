package com.bloomcode.ide.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.bloomcode.ide.core.Redactor
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The GitHub token live ONLY here: AES-256-GCM with a key that never leaves
 * the Android Keystore. They are never written into project folders, so they cannot be committed or exported.
 */
class SecretStore(private val context: Context, private val profileId: () -> String = { Profile.DEFAULT_ID }) {
    private val file: File get() = File(context.filesDir, ProfileStore.secretsFileName(profileId()))
    private var cacheFor: String? = null
    private val alias = "bloomcode_secrets_v1"
    private var cache: JSONObject? = null

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build(),
        )
        return gen.generateKey()
    }

    @Synchronized private fun load(): JSONObject {
        if (cacheFor != profileId()) { cache = null; cacheFor = profileId() }
        cache?.let { return it }
        val obj = try {
            if (!file.exists()) JSONObject() else {
                val raw = Base64.decode(file.readText(), Base64.NO_WRAP)
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
                JSONObject(String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8))
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { JSONObject() }
        cache = obj
        return obj
    }

    @Synchronized private fun save(obj: JSONObject) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val enc = c.doFinal(obj.toString().toByteArray(Charsets.UTF_8))
        val tmp = File(file.parentFile, "secrets.tmp")
        tmp.writeText(Base64.encodeToString(c.iv + enc, Base64.NO_WRAP))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        cache = obj
        syncRedactor()
    }

    @Synchronized fun gitToken(): String? = load().optString("git_token").ifEmpty { null }
    @Synchronized fun setGitToken(token: String?) {
        val obj = load()
        if (token.isNullOrEmpty()) { obj.remove("git_token"); obj.remove("github_login") }
        else {
            // A different token may belong to a different GitHub account: forget the old login so it is looked up again.
            if (obj.optString("git_token") != token) obj.remove("github_login")
            obj.put("git_token", token)
        }
        save(obj)
    }

    /** Login name of the signed-in GitHub account (not secret, but kept next to the token so both are cleared together). */
    @Synchronized fun githubLogin(): String? = load().optString("github_login").ifEmpty { null }
    @Synchronized fun setGithubLogin(login: String?) {
        val obj = load(); if (login.isNullOrEmpty()) obj.remove("github_login") else obj.put("github_login", login); save(obj)
    }

    /** Discord bot tokens by bot id. Same encrypted file as the GitHub token: never written into a project, a commit or a backup folder. */
    @Synchronized fun botTokens(): List<String> = load().optJSONObject("bot_tokens")?.let { o ->
        o.keys().asSequence().map { o.optString(it) }.filter { it.isNotEmpty() }.toList()
    } ?: emptyList()

    @Synchronized fun botToken(id: String): String? = load().optJSONObject("bot_tokens")?.optString(id)?.ifEmpty { null }
    @Synchronized fun setBotToken(id: String, token: String?) {
        val obj = load()
        val bag = obj.optJSONObject("bot_tokens") ?: JSONObject()
        if (token.isNullOrEmpty()) bag.remove(id) else bag.put(id, token)
        obj.put("bot_tokens", bag)
        save(obj)
    }

    /** Discord webhook link: anyone holding it can post, so it is stored like a token. */
    @Synchronized fun webhook(): String = load().optString("webhook")
    @Synchronized fun setWebhook(link: String) { save(load().put("webhook", link)) }

    /** Saved webhooks as name to link. */
    @Synchronized fun webhooks(): Map<String, String> {
        val o = load().optJSONObject("webhooks") ?: return emptyMap()
        return o.keys().asSequence().associateWith { o.getString(it) }
    }
    @Synchronized fun setSavedWebhook(name: String, link: String?) {
        val obj = load(); val bag = obj.optJSONObject("webhooks") ?: JSONObject()
        if (link == null) bag.remove(name) else bag.put(name, link)
        save(obj.put("webhooks", bag))
    }

    /** Id of the message last sent for a design through a webhook, so it can be edited. */
    @Synchronized fun sentMessage(key: String): String = load().optJSONObject("sent_messages")?.optString(key).orEmpty()
    @Synchronized fun setSentMessage(key: String, id: String) {
        val obj = load(); val bag = obj.optJSONObject("sent_messages") ?: JSONObject()
        save(obj.put("sent_messages", bag.put(key, id)))
    }

    /** Deletes the OpenAI sign-in or API key that older versions stored. */
    @Synchronized fun removeOldChatGptLogin() {
        val obj = load(); if (obj.has("chatgpt")) { obj.remove("chatgpt"); save(obj) }
    }

    /** Plain copy of every stored secret, only for a passphrase-encrypted backup. */
    @Synchronized fun exportAll(): JSONObject = JSONObject(load().toString()).apply { remove("chatgpt") }
    @Synchronized fun importAll(o: JSONObject) { val cur = load(); for (k in o.keys()) cur.put(k, o.get(k)); save(cur) }

    /** Registers every secret value with the log redactor. Call at start-up and after changes. */
    @Synchronized fun syncRedactor() {
        val values = ArrayList<String>()
        load().optString("git_token").takeIf { it.isNotEmpty() }?.let { values += it }
        load().optJSONObject("bot_tokens")?.let { bag -> for (k in bag.keys()) bag.optString(k).takeIf { it.isNotEmpty() }?.let { values += it } }
        webhook().takeIf { it.isNotEmpty() }?.let { values += it }
        values += webhooks().values
        Redactor.replaceAll(values)
    }
}
