package com.cahangir.launcher.core.cahangir

import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Sealed-box format for the device credential file: version(1) | ivLength(1) | iv | AES-GCM ciphertext+tag.
 * The key lives in the Android Keystore (see TokenVault) and never leaves it; this codec is pure JCA and
 * unit-tested with a software key. Any tampering or a different key makes [open] return null.
 */
object VaultCodec {
    private const val VERSION: Byte = 1
    private const val AAD = "cahangir-launcher-vault-v1"

    fun seal(key: SecretKey, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key) // the provider generates a fresh random IV
        cipher.updateAAD(AAD.toByteArray())
        val iv = cipher.iv
        val ct = cipher.doFinal(plaintext)
        return ByteBuffer.allocate(2 + iv.size + ct.size).put(VERSION).put(iv.size.toByte()).put(iv).put(ct).array()
    }

    fun open(key: SecretKey, sealed: ByteArray): ByteArray? = try {
        val buf = ByteBuffer.wrap(sealed)
        if (buf.get() != VERSION) null else {
            val iv = ByteArray(buf.get().toInt().also { require(it in 12..16) }).also { buf.get(it) }
            val ct = ByteArray(buf.remaining()).also { buf.get(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(AAD.toByteArray())
            cipher.doFinal(ct)
        }
    } catch (_: Exception) {
        null
    }
}
