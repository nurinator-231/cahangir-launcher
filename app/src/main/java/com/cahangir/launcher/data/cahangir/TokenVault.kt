package com.cahangir.launcher.data.cahangir

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import com.cahangir.launcher.core.cahangir.CahangirJson
import com.cahangir.launcher.core.cahangir.VaultCodec
import com.cahangir.launcher.core.cahangir.flag
import com.cahangir.launcher.core.cahangir.jsonObjectOf
import com.cahangir.launcher.core.cahangir.str
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The device's identity and credential: server address, device id, device token. Encrypted with an
 * AES-256-GCM key that is generated inside the Android Keystore (non-exportable). Stored in the app's
 * private files directory, which is excluded from backups (allowBackup=false). Never logged.
 *
 * If the Keystore key becomes unusable (for example after a device restore), the file can't be
 * decrypted: the vault reports "not paired" and the user pairs again. Local data is not lost.
 */
class TokenVault(context: Context) {
    /**
     * [lastServer] / [lastServerLan]: the address this phone last used (not a secret), kept after unpairing so joining
     * again by QR can show the code at once; [lastServerLan] = the user allowed plain http on a home network for it.
     */
    data class Identity(
        val deviceId: String, val serverUrl: String?, val token: String?, val encryptedTransport: Boolean,
        val lastServer: String? = null, val lastServerLan: Boolean = false,
    ) {
        val paired: Boolean get() = !serverUrl.isNullOrBlank() && !token.isNullOrBlank()
    }

    private val file = File(context.filesDir, "cahangir/vault.bin")
    private val lock = Any()
    @Volatile private var cached: Identity? = null

    fun read(): Identity = synchronized(lock) {
        cached ?: load().also { cached = it }
    }

    fun write(identity: Identity) = synchronized(lock) {
        val json = jsonObjectOf("device_id" to identity.deviceId, "server_url" to identity.serverUrl, "token" to identity.token, "encrypted" to if (identity.encryptedTransport) 1 else 0,
            "last_server" to (identity.serverUrl ?: identity.lastServer), "last_server_lan" to if (identity.lastServerLan) 1 else 0)
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeBytes(VaultCodec.seal(key(), json.toString().toByteArray()))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        cached = identity
    }

    /** Forgets the server and token; keeps the device id (it names this device's reminder ownership). */
    fun clearCredentials() = write(read().let { it.copy(serverUrl = null, token = null, lastServer = it.serverUrl ?: it.lastServer) })

    private fun load(): Identity {
        if (file.exists()) {
            val plain = try { VaultCodec.open(key(), file.readBytes()) } catch (e: Exception) { null }
            val o = plain?.let { try { CahangirJson.parseToJsonElement(String(it)) as? JsonObject } catch (_: Exception) { null } }
            if (o != null) return Identity(o.str("device_id") ?: newDeviceId(), o.str("server_url"), o.str("token"), o.flag("encrypted"),
                o.str("last_server"), o.flag("last_server_lan"))
            Log.w(TAG, "Credential file unreadable (Keystore key changed?); pairing is needed again")
        }
        return Identity(newDeviceId(), null, null, false).also { write(it) }
    }

    private fun newDeviceId(): String {
        val model = Build.MODEL.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(24).ifEmpty { "android" }
        return "launcher-$model-${UUID.randomUUID().toString().take(8)}"
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return gen.generateKey()
    }

    companion object {
        private const val ALIAS = "cahangir_launcher_vault_v1"
        private const val TAG = "CahangirVault"
    }
}
