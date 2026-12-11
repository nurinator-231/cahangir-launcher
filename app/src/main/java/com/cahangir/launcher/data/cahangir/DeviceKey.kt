package com.cahangir.launcher.data.cahangir

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.cahangir.launcher.core.cahangir.DeviceSigner
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/**
 * This phone's device key for QR pairing: ECDSA P-256 generated inside the Android Keystore (non-exportable,
 * hardware-backed where the phone has it). The server stores only the public key; the private key never leaves
 * the Keystore. Kept across unpairing, so the server sees the same key fingerprint for this phone.
 * (Ed25519, which Copilot uses, is not available in the Keystore on Android 10; the server accepts both.)
 */
class DeviceKey : DeviceSigner {
    private val keyStore: KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun entry(): KeyStore.PrivateKeyEntry {
        (keyStore.getEntry(ALIAS, null) as? KeyStore.PrivateKeyEntry)?.let { return it }
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER).apply {
            initialize(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build(),
            )
        }.generateKeyPair()
        return keyStore.getEntry(ALIAS, null) as KeyStore.PrivateKeyEntry
    }

    override val publicKey: String by lazy { b64(entry().certificate.publicKey.encoded) }

    override fun sign(message: ByteArray): String {
        val key: PrivateKey = entry().privateKey
        return b64(Signature.getInstance("SHA256withECDSA").run { initSign(key); update(message); sign() })
    }

    private fun b64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "cahangir_device_key_v1"
    }
}
