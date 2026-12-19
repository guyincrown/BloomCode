package com.bloomcode.ide.data

import android.content.Context
import com.bloomcode.ide.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * One zip: manifest.json (says exactly what is inside), profiles.json, settings/<id>.json, hub/<id>.json,
 * offline-queue.json, projects/... Secrets are NEVER included unless a passphrase is given; then secrets.enc holds
 * them (AES-256-GCM, key = PBKDF2-HMAC-SHA256 of the passphrase, 200 000 iterations).
 */
class BackupManager(private val ctx: Context, private val c: AppContainer) {
    class Summary(val profiles: Int, val projects: Int, val withSecrets: Boolean, val createdAt: Long)

    private val projectsDir = File(ctx.filesDir, "projects")

    suspend fun write(out: OutputStream, passphrase: String?): Summary = withContext(Dispatchers.IO) {
        val zip = ZipOutputStream(out.buffered())
        fun put(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
        val list = c.profiles.profiles.value
        put("profiles.json", JSONObject().put("active", c.profiles.activeProfileId).put("profiles", JSONArray().also { a -> list.forEach { a.put(it.toJson()) } }).toString().toByteArray())
        val secrets = JSONObject()
        for (p in list) {
            put("settings/${p.id}.json", c.settingsRepo.exportJson(p.id).toString().toByteArray())
            put("hub/${p.id}.json", hubJson(p.id).toString().toByteArray())
            if (!passphrase.isNullOrEmpty()) {
                val f = File(ctx.filesDir, ProfileStore.secretsFileName(p.id))
                // The secrets file is already Keystore-encrypted and useless elsewhere, so decrypt through SecretStore.
                secrets.put(p.id, SecretStore(ctx) { p.id }.exportAll())
            }
        }
        for (p in list) Avatars.file(ctx, p.id).takeIf { it.exists() }?.let { put("avatars/${p.id}.jpg", it.readBytes()) }
        File(ctx.filesDir, "offline_queue.json").takeIf { it.exists() }?.let { put("offline-queue.json", it.readBytes()) }
        File(ctx.filesDir, "projects.json").takeIf { it.exists() }?.let { put("projects.json", it.readBytes()) }
        var projects = 0
        projectsDir.listFiles()?.filter { it.isDirectory }?.forEach { d ->
            projects++
            d.walkTopDown().filter { it.isFile && !isSecretFile(it) && !it.path.contains("/node_modules/") && !it.path.contains("/.git/objects/") }.forEach { f ->
                zip.putNextEntry(ZipEntry("projects/" + f.relativeTo(projectsDir).path.replace('\\', '/'))); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
        }
        val withSecrets = !passphrase.isNullOrEmpty()
        if (withSecrets) put("secrets.enc", encrypt(secrets.toString().toByteArray(), passphrase!!))
        val now = System.currentTimeMillis()
        put("manifest.json", JSONObject().put("app", "BloomCode").put("format", 1).put("createdAt", now).put("profiles", list.size).put("projects", projects)
            .put("includes", JSONArray(listOf("profiles", "settings", "hub preferences (watched repos, notification toggles)", "offline commit queue", "profile pictures", "project files (without node_modules, .env and key files)") + if (withSecrets) listOf("secrets (encrypted with your passphrase)") else emptyList<String>()))
            .put("excludes", JSONArray(listOf("saved SSH hosts passwords", "GitHub tokens") .filter { !withSecrets } + listOf("Discord/Google sessions"))).toString(2).toByteArray())
        zip.finish(); zip.flush()
        Summary(list.size, projects, withSecrets, now)
    }

    /** Restores everything in the zip over the current data. Wrong passphrase => secrets are skipped, the rest still restores. */
    suspend fun read(input: InputStream, passphrase: String?): String = withContext(Dispatchers.IO) {
        val tmp = File(ctx.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        val entries = HashMap<String, File>()
        ZipInputStream(input.buffered()).use { z ->
            var e = z.nextEntry
            while (e != null) {
                val target = File(tmp, e.name)
                if (!e.isDirectory && target.canonicalPath.startsWith(tmp.canonicalPath + File.separator)) {   // blocks zip-slip
                    target.parentFile?.mkdirs(); target.outputStream().use { z.copyTo(it) }; entries[e.name] = target
                }
                e = z.nextEntry
            }
        }
        val prof = entries["profiles.json"] ?: throw IllegalStateException("This file is not a BloomCode backup.")
        val o = JSONObject(prof.readText()); val arr = o.getJSONArray("profiles")
        val list = (0 until arr.length()).map { Profile.fromJson(arr.getJSONObject(it)) }
        c.profiles.replaceAll(list, o.optString("active"))
        for (p in list) {
            entries["settings/${p.id}.json"]?.let { c.settingsRepo.importJson(p.id, JSONObject(it.readText())) }
            entries["hub/${p.id}.json"]?.let { applyHub(p.id, JSONObject(it.readText())) }
        }
        for (p in list) entries["avatars/${p.id}.jpg"]?.copyTo(Avatars.file(ctx, p.id), true)
        entries["offline-queue.json"]?.let { it.copyTo(File(ctx.filesDir, "offline_queue.json"), true) }
        entries["projects.json"]?.let { it.copyTo(File(ctx.filesDir, "projects.json"), true) }
        var restored = 0
        for ((name, f) in entries) if (name.startsWith("projects/")) {
            val dest = File(projectsDir, name.removePrefix("projects/"))
            if (dest.canonicalPath.startsWith(projectsDir.canonicalPath + File.separator)) { dest.parentFile?.mkdirs(); f.copyTo(dest, true); restored++ }
        }
        var secretsNote = "Secrets were not in this backup. Sign in to GitHub again."
        entries["secrets.enc"]?.let { enc ->
            secretsNote = if (passphrase.isNullOrEmpty()) "This backup has secrets but no passphrase was given, so they were skipped."
            else try {
                val s = JSONObject(String(decrypt(enc.readBytes(), passphrase)))
                for (id in s.keys()) SecretStore(ctx) { id }.importAll(s.getJSONObject(id))
                "Secrets restored."
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { "Wrong passphrase: secrets were skipped." }
        }
        tmp.deleteRecursively()
        c.secrets.syncRedactor()
        "Restored ${list.size} profile(s) and $restored project file(s). $secretsNote"
    }

    private fun isSecretFile(f: File): Boolean {
        val n = f.name.lowercase()
        return n == ".env" || n.startsWith(".env.") && n != ".env.example" || n.endsWith(".pem") || n.endsWith(".key") || n.endsWith(".jks") || n == "id_rsa" || n == "credentials.json"
    }

    private fun hubJson(id: String): JSONObject {
        val sp = ctx.getSharedPreferences(ProfileStore.hubPrefsName(id), Context.MODE_PRIVATE)
        val o = JSONObject()
        for ((k, v) in sp.all) when (v) {
            is Boolean -> o.put(k, JSONObject().put("t", "b").put("v", v))
            is String -> o.put(k, JSONObject().put("t", "s").put("v", v))
            is Set<*> -> o.put(k, JSONObject().put("t", "S").put("v", JSONArray(v.map { it.toString() })))
        }
        return o
    }

    private fun applyHub(id: String, o: JSONObject) {
        val ed = ctx.getSharedPreferences(ProfileStore.hubPrefsName(id), Context.MODE_PRIVATE).edit().clear()
        for (k in o.keys()) { val e = o.getJSONObject(k)
            when (e.getString("t")) {
                "b" -> ed.putBoolean(k, e.getBoolean("v")); "s" -> ed.putString(k, e.getString("v"))
                "S" -> ed.putStringSet(k, (0 until e.getJSONArray("v").length()).map { e.getJSONArray("v").getString(it) }.toSet())
            } }
        ed.apply()
    }

    companion object {
        private const val ITER = 200_000
        private fun key(pass: String, salt: ByteArray) = SecretKeySpec(
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pass.toCharArray(), salt, ITER, 256)).encoded, "AES")
        fun encrypt(data: ByteArray, pass: String): ByteArray {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }; val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key(pass, salt), GCMParameterSpec(128, iv))
            return salt + iv + c.doFinal(data)
        }
        fun decrypt(blob: ByteArray, pass: String): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(pass, blob.copyOfRange(0, 16)), GCMParameterSpec(128, blob.copyOfRange(16, 28)))
            return c.doFinal(blob, 28, blob.size - 28)
        }
    }
}
