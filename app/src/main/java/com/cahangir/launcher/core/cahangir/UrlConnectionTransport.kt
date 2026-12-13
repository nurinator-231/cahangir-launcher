package com.cahangir.launcher.core.cahangir

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection

/**
 * [HttpTransport] on the platform HttpURLConnection (no extra HTTP library). TLS uses the system trust
 * store with normal certificate and host-name validation; nothing here relaxes it. Never logs headers or bodies.
 */
class UrlConnectionTransport(
    private val maxResponseBytes: Int = 8 * 1024 * 1024,
    /** How a connection is opened; Flight Mode binds it to the Wi-Fi network that holds the Copilot address. */
    private val open: (URL) -> URLConnection = { it.openConnection() },
) : HttpTransport {
    override fun execute(request: HttpRequest): HttpResponse {
        val conn = try {
            open(URL(request.url)) as HttpURLConnection
        } catch (e: Exception) {
            throw IOException("bad url", e)
        }
        try {
            conn.requestMethod = request.method
            conn.instanceFollowRedirects = false // a redirect could carry the bearer token elsewhere
            conn.useCaches = false
            conn.connectTimeout = minOf(request.timeoutMs, 8_000)
            conn.readTimeout = request.timeoutMs
            request.headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (request.body != null) {
                val bytes = request.body.toByteArray(Charsets.UTF_8)
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { s ->
                val buf = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                while (true) {
                    val n = s.read(chunk)
                    if (n < 0) break
                    buf.write(chunk, 0, n)
                    if (buf.size() > maxResponseBytes) throw IOException("response too large")
                }
                buf.toString(Charsets.UTF_8.name())
            } ?: ""
            return HttpResponse(code, text, conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull(),
                conn.getHeaderField("X-Cahangir-Error")?.trim()?.take(40)?.ifEmpty { null })
        } finally {
            conn.disconnect()
        }
    }
}
