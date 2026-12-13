package com.bloomcode.ide.hub

import com.goterl.lazysodium.LazySodiumAndroid
import com.goterl.lazysodium.SodiumAndroid

/** libsodium sealed box (crypto_box_seal) through lazysodium-android: the format GitHub expects for Actions secrets. */
object SecretSeal {
    private const val SEAL_BYTES = 48 // crypto_box_SEALBYTES

    fun seal(message: ByteArray, publicKey: ByteArray): ByteArray {
        if (publicKey.size != 32) throw GhException("GitHub returned an unexpected public key.")
        val out = ByteArray(message.size + SEAL_BYTES)
        val ok = try { LazySodiumAndroid(SodiumAndroid()).cryptoBoxSeal(out, message, message.size.toLong(), publicKey) } catch (e: Throwable) { false }
        if (!ok) throw GhException("Could not encrypt the secret on this device.")
        return out
    }
}
