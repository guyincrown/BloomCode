package com.bloomcode.ide.apk

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.android.apksig.ApkSigner
import com.bloomcode.ide.data.IdeException
import com.bloomcode.ide.ui.screens.isSensitiveForExport
import com.bloomshell.SiteFiles
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Date

/** Packs a website project into an installable APK, on the phone. */
object ApkBuilder {
    private const val ALIAS = "bloom_apk_signer"
    private const val MAX_BYTES = 150L * 1024 * 1024

    /** Returns the number of website files packed. */
    fun build(context: Context, projectDir: File, projectId: String, appName: String, out: Uri): Int {
        val entry = SiteFiles.findEntry(projectDir)
            ?: throw IdeException("No .html file found. APK building works for HTML, CSS and JavaScript websites")
        val assets = LinkedHashMap<String, File>()
        var total = 0L
        // Secrets such as .env and keys never go into an APK: anyone can unzip one.
        projectDir.walkTopDown()
            .onEnter { it == projectDir || (it.name != "node_modules" && it.name != ".git") }
            .filter { it.isFile && !isSensitiveForExport(it.name) && it.canonicalPath.startsWith(projectDir.canonicalPath + File.separator) }
            .forEach {
                total += it.length()
                if (total > MAX_BYTES) throw IdeException("The project is larger than 150 MB")
                assets["assets/www/" + it.relativeTo(projectDir).path] = it
            }

        val work = File(context.cacheDir, "apk").apply { mkdirs() }
        val template = File(work, "template.apk")
        val unsigned = File(work, "unsigned.apk")
        val signed = File(work, "signed.apk")
        try {
            context.assets.open("webshell.bin").use { i -> template.outputStream().use { i.copyTo(it) } }
            assets["assets/entry.txt"] = File(work, "entry.txt").apply { writeText(entry) }
            val slug = appName.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.take(20)
            // The same project always gets the same package, so a rebuilt APK updates the installed app.
            val pkg = "app.bloom.a$slug" + Integer.toHexString(projectId.hashCode())
            val icon = File(projectDir, "icon.png").takeIf { it.isFile && it.length() < 1_000_000 }?.readBytes()
                ?.takeIf { it.size > 8 && it[1] == 'P'.code.toByte() && it[2] == 'N'.code.toByte() && it[3] == 'G'.code.toByte() }
            ApkPatcher.build(template, unsigned, mapOf("com.bloomshell.template" to pkg, "BloomShellAppName" to appName), icon, assets)
            sign(unsigned, signed)
            context.contentResolver.openOutputStream(out, "wt")?.use { o -> signed.inputStream().use { it.copyTo(o) } }
                ?: throw IdeException("Could not write the APK")
            return assets.size - 1
        } finally {
            work.deleteRecursively()
        }
    }

    /** Signs with a key that lives in Android's keystore on this phone. Uninstalling BloomCode deletes it. */
    private fun sign(input: File, output: File) {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(ALIAS)) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
                initialize(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                        .setKeySize(2048)
                        .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                        .setCertificateNotAfter(Date(System.currentTimeMillis() + 30L * 365 * 24 * 3600 * 1000))
                        .build(),
                )
                generateKeyPair()
            }
        }
        val signer = ApkSigner.SignerConfig.Builder(
            "bloom", store.getKey(ALIAS, null) as PrivateKey, listOf(store.getCertificate(ALIAS) as X509Certificate),
        ).build()
        ApkSigner.Builder(listOf(signer)).setInputApk(input).setOutputApk(output)
            .setMinSdkVersion(26).setV1SigningEnabled(false).setV2SigningEnabled(true).build().sign()
    }
}
