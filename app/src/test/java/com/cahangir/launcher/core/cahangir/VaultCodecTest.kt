package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import javax.crypto.KeyGenerator

class VaultCodecTest {
    private fun key() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test fun roundTripTamperAndWrongKey() {
        val k = key()
        val secret = """{"token":"cg_secret_value"}""".toByteArray()
        val sealed = VaultCodec.seal(k, secret)
        assertArrayEquals(secret, VaultCodec.open(k, sealed))
        assertFalse("ciphertext must not contain the token", String(sealed, Charsets.ISO_8859_1).contains("cg_secret_value"))
        val other = VaultCodec.seal(k, secret)
        assertFalse("fresh IV every time", sealed.contentEquals(other))
        val tampered = sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertNull(VaultCodec.open(k, tampered))
        assertNull(VaultCodec.open(key(), sealed))
        assertNull(VaultCodec.open(k, byteArrayOf(9, 12)))
    }
}
