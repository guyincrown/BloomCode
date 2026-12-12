package com.bloomcode.ide.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.bloomcode.ide.core.Redactor
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class EnvVar(val key: String, val value: String, val secret: Boolean)

/**
 * Secrets (per-project environment variables, GitHub token) live ONLY here: AES-256-GCM with a key that never leaves
 * the Android Keystore. They are never written into project folders, so they cannot be committed or exported.
 */
class SecretStore(context: Context) {
    private val file = File(context.filesDir, "secrets.bin")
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
        cache?.let { return it }
        val obj = try {
            if (!file.exists()) JSONObject() else {
                val raw = Base64.decode(file.readText(), Base64.NO_WRAP)
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
                JSONObject(String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8))
            }
        } catch (e: Exception) { JSONObject() }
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

    @Synchronized fun env(projectId: String): List<EnvVar> {
        val arr = load().optJSONObject("env")?.optJSONArray(projectId) ?: return emptyList()
        return (0 until arr.length()).map { val o = arr.getJSONObject(it); EnvVar(o.getString("k"), o.getString("v"), o.optBoolean("s", true)) }
    }

    @Synchronized fun setEnv(projectId: String, vars: List<EnvVar>) {
        val obj = load()
        val all = obj.optJSONObject("env") ?: JSONObject().also { obj.put("env", it) }
        all.put(projectId, JSONArray().also { a -> vars.forEach { a.put(JSONObject().put("k", it.key).put("v", it.value).put("s", it.secret)) } })
        save(obj)
    }

    @Synchronized fun deleteProject(projectId: String) {
        val obj = load(); obj.optJSONObject("env")?.remove(projectId); save(obj)
    }

    @Synchronized fun gitToken(): String? = load().optString("git_token").ifEmpty { null }
    @Synchronized fun setGitToken(token: String?) {
        val obj = load(); if (token.isNullOrEmpty()) obj.remove("git_token") else obj.put("git_token", token); save(obj)
    }

    /** Registers every secret value with the log redactor. Call at start-up and after changes. */
    @Synchronized fun syncRedactor() {
        val values = ArrayList<String>()
        load().optString("git_token").takeIf { it.isNotEmpty() }?.let { values += it }
        val env = load().optJSONObject("env")
        env?.keys()?.forEach { id ->
            val a = env.getJSONArray(id)
            for (i in 0 until a.length()) { val o = a.getJSONObject(i); if (o.optBoolean("s", true)) values += o.getString("v") }
        }
        Redactor.replaceAll(values)
    }
}
