package com.cahangir.launcher.core.cahangir

import java.net.URI

/**
 * Which Cahangir server addresses the launcher accepts. Pure, unit-tested.
 *
 *  - `https://…` is always allowed (normal system certificate validation, nothing is relaxed).
 *  - `http://…` is allowed only where the network itself protects the traffic: the Tailscale
 *    address range 100.64.0.0/10 and MagicDNS names (`*.ts.net`), whose traffic is WireGuard-encrypted,
 *    and loopback (emulator/development).
 *  - `http://` to a home-network address (10/8, 172.16/12, 192.168/16, `*.local`) is unencrypted on
 *    that Wi-Fi, so it is accepted only after the user explicitly acknowledges that ([allowInsecureLan]).
 *  - Any other plain-HTTP address (the public internet) is refused.
 */
object ServerAddress {
    enum class Problem { EMPTY, INVALID, UNSUPPORTED_SCHEME, CREDENTIALS_IN_URL, PUBLIC_HTTP, LAN_HTTP_NEEDS_CONSENT }

    sealed interface Result {
        data class Ok(val baseUrl: String, val encrypted: Boolean) : Result
        data class Rejected(val problem: Problem) : Result
    }

    fun parse(input: String, allowInsecureLan: Boolean = false): Result {
        val raw = input.trim()
        if (raw.isEmpty()) return Result.Rejected(Problem.EMPTY)
        val withScheme = if ("://" in raw) raw else "http://$raw"
        val uri = try { URI(withScheme) } catch (_: Exception) { return Result.Rejected(Problem.INVALID) }
        val scheme = uri.scheme?.lowercase() ?: return Result.Rejected(Problem.INVALID)
        val host = uri.host?.lowercase()?.trim('[', ']') ?: return Result.Rejected(Problem.INVALID)
        if (uri.rawUserInfo != null) return Result.Rejected(Problem.CREDENTIALS_IN_URL)
        if (uri.rawQuery != null || uri.rawFragment != null) return Result.Rejected(Problem.INVALID)
        if (scheme != "http" && scheme != "https") return Result.Rejected(Problem.UNSUPPORTED_SCHEME)
        val port = if (uri.port in 1..65535) ":${uri.port}" else if (uri.port == -1) "" else return Result.Rejected(Problem.INVALID)
        val path = (uri.rawPath ?: "").trimEnd('/')
        val base = "$scheme://${if (':' in host) "[$host]" else host}$port$path"
        if (scheme == "https") return Result.Ok(base, encrypted = true)
        return when (classify(host)) {
            HostKind.TAILNET, HostKind.LOOPBACK -> Result.Ok(base, encrypted = classify(host) == HostKind.TAILNET)
            HostKind.LAN -> if (allowInsecureLan) Result.Ok(base, encrypted = false) else Result.Rejected(Problem.LAN_HTTP_NEEDS_CONSENT)
            HostKind.PUBLIC -> Result.Rejected(Problem.PUBLIC_HTTP)
        }
    }

    enum class HostKind { TAILNET, LOOPBACK, LAN, PUBLIC }

    fun classify(host: String): HostKind {
        val h = host.lowercase()
        if (h == "localhost" || h == "::1") return HostKind.LOOPBACK
        if (h.endsWith(".ts.net")) return HostKind.TAILNET
        if (h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home.arpa")) return HostKind.LAN
        val ip = ipv4(h) ?: return if (h.startsWith("fd7a:115c:a1e0:")) HostKind.TAILNET else HostKind.PUBLIC
        val (a, b) = ip[0] to ip[1]
        return when {
            a == 127 -> HostKind.LOOPBACK
            a == 100 && b in 64..127 -> HostKind.TAILNET // 100.64.0.0/10 (Tailscale CGNAT range)
            a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) -> HostKind.LAN
            else -> HostKind.PUBLIC
        }
    }

    private fun ipv4(h: String): IntArray? {
        val parts = h.split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in 0 until 4) out[i] = parts[i].toIntOrNull()?.takeIf { it in 0..255 && parts[i].length <= 3 } ?: return null
        return out
    }
}
