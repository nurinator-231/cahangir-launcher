package com.cahangir.asistan.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The line between the phone and the user's own computer. Both know the code that the computer showed once; everything is
 * encrypted (AES-256-CBC) and signed (HMAC-SHA256) with keys made anew for each connection, so others on the same Wi-Fi see
 * nothing, and can't join, repeat or change anything. The other end is pc/Wire.cs. Pure Java.
 */
class Wire private constructor(private val socket: Socket, private val send: Keys, private val take: Keys) : AutoCloseable {
    private class Keys(val enc: SecretKeySpec, val mac: SecretKeySpec) { var n = 0L }
    private val out = DataOutputStream(socket.getOutputStream().buffered(1 shl 16)); private val inp = DataInputStream(socket.getInputStream().buffered(1 shl 16))

    fun send(data: ByteArray, count: Int = data.size) {
        val iv = ByteArray(16).also(random::nextBytes)
        val body = Cipher.getInstance("AES/CBC/PKCS5Padding").run { init(Cipher.ENCRYPT_MODE, send.enc, IvParameterSpec(iv)); doFinal(data, 0, count) }
        out.writeInt(body.size); out.write(iv); out.write(body); out.write(sign(send, iv, body)); out.flush()
    }
    fun send(text: String) = send(text.toByteArray())

    fun take(): ByteArray {
        val n = inp.readInt(); if (n !in 16..MOST) throw IOException("bad length")
        val iv = ByteArray(16).also(inp::readFully); val body = ByteArray(n).also(inp::readFully); val mac = ByteArray(32).also(inp::readFully)
        if (!MessageDigest.isEqual(mac, sign(take, iv, body))) throw IOException("bad signature")
        return Cipher.getInstance("AES/CBC/PKCS5Padding").run { init(Cipher.DECRYPT_MODE, take.enc, IvParameterSpec(iv)); doFinal(body) }
    }
    fun takeText() = String(take())

    private fun sign(k: Keys, iv: ByteArray, body: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(k.mac); val n = k.n++; for (i in 7 downTo 0) update((n shr (8 * i)).toByte()); update(iv); doFinal(body)
    }
    override fun close() = try { socket.close() } catch (_: IOException) {}

    companion object {
        const val PORT = 22426
        const val MOST = (1 shl 20) + 64
        private val HELLO = "CAHANGIR1".toByteArray()
        private val random = SecureRandom()
        private const val LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

        /** The code as typed, without spaces and dashes; null when it can't be one. */
        fun code(typed: String): String? = typed.uppercase(java.util.Locale.ROOT).filter { it in LETTERS }.takeIf { it.length == 16 }

        /** Slow on purpose; kept after the first time. */
        fun key(code: String): ByteArray = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(code.toCharArray(), "cahangir-pair-1".toByteArray(), 200_000, 256)).encoded

        private fun keys(key: ByteArray, a: ByteArray, b: ByteArray, way: String): Keys {
            fun make(what: String) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); update(a); update(b); doFinal("$way-$what".toByteArray()) }
            return Keys(SecretKeySpec(make("enc"), "AES"), SecretKeySpec(make("mac"), "HmacSHA256"))
        }

        /** Connects as the phone. The first exchange proves that both know the code. */
        fun call(host: String, port: Int, key: ByteArray, wait: Int): Wire {
            val s = Socket()
            try {
                s.connect(InetSocketAddress(host, port), wait); s.soTimeout = maxOf(wait, 4000); s.tcpNoDelay = true
                val a = ByteArray(16).also(random::nextBytes)
                s.getOutputStream().run { write(HELLO); write(a); flush() }
                val b = ByteArray(16); DataInputStream(s.getInputStream()).readFully(b)
                val w = Wire(s, keys(key, a, b, "phone"), keys(key, a, b, "pc"))
                w.send("hello"); if (w.takeText() != "hello") throw IOException("not ours")
                s.soTimeout = 30_000
                return w
            } catch (e: Exception) { s.close(); throw e }
        }
    }
}
