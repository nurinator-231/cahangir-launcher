package com.cahangir.launcher.data.flight

import android.content.Context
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
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The Copilot connection: address and either the device token from 6-digit pairing, or (connected through the
 * CahangirAI server) the mesh key, this phone's server device id and Copilot's device id. AES-256-GCM with a non-exportable
 * Android Keystore key (its own alias, separate from the CahangirAI credential), in private storage that is
 * excluded from backups. The token is never logged or shown.
 */
class CopilotVault(context: Context) {
    data class Link(
        val baseUrl: String, val encrypted: Boolean, val token: String?, val deviceId: String?,
        val meshKey: String? = null, val meshDeviceId: String? = null, val copilotId: String? = null,
    ) {
        /** Connected through the CahangirAI server (no 6-digit pairing). */
        val viaServer: Boolean get() = token == null && meshKey != null && meshDeviceId != null
        override fun toString() = "Link($baseUrl, viaServer=$viaServer)"
    }

    private val file = File(context.filesDir, "flight/copilot.bin")
    private val lock = Any()
    @Volatile private var cached: Link? = null
    @Volatile private var loaded = false

    fun read(): Link? = synchronized(lock) {
        if (!loaded) { cached = load(); loaded = true }
        cached
    }

    fun write(link: Link?) = synchronized(lock) {
        if (link == null) {
            file.delete()
        } else {
            val json = jsonObjectOf("base_url" to link.baseUrl, "encrypted" to if (link.encrypted) 1 else 0,
                "token" to link.token, "device_id" to link.deviceId,
                "mesh_key" to link.meshKey, "mesh_device_id" to link.meshDeviceId, "copilot_id" to link.copilotId)
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeBytes(VaultCodec.seal(key(), json.toString().toByteArray()))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
        cached = link
        loaded = true
    }

    private fun load(): Link? {
        if (!file.exists()) return null
        val plain = try { VaultCodec.open(key(), file.readBytes()) } catch (_: Exception) { null }
        val o = plain?.let { try { CahangirJson.parseToJsonElement(String(it)) as? JsonObject } catch (_: Exception) { null } }
        if (o == null) {
            Log.w(TAG, "Copilot link unreadable (Keystore key changed?); pair again")
            return null
        }
        val url = o.str("base_url") ?: return null
        return Link(url, o.flag("encrypted"), o.str("token"), o.str("device_id"),
            o.str("mesh_key"), o.str("mesh_device_id"), o.str("copilot_id"))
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
        private const val ALIAS = "cahangir_launcher_copilot_v1"
        private const val TAG = "CopilotVault"
    }
}
