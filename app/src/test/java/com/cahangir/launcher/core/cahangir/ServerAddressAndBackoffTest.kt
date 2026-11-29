package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.core.cahangir.ServerAddress.Problem
import com.cahangir.launcher.core.cahangir.ServerAddress.Result.Ok
import com.cahangir.launcher.core.cahangir.ServerAddress.Result.Rejected
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ServerAddressAndBackoffTest {
    @Test fun httpsAlwaysAllowed() {
        assertEquals(Ok("https://cahangir.example.org", true), ServerAddress.parse("https://cahangir.example.org/"))
        assertEquals(Ok("https://box.tail1234.ts.net:8443", true), ServerAddress.parse(" https://box.tail1234.ts.net:8443 "))
    }

    @Test fun httpOnlyOnTailnetOrLoopback() {
        assertEquals(Ok("http://100.101.102.103:8000", true), ServerAddress.parse("100.101.102.103:8000"))
        assertEquals(Ok("http://debian.tail1234.ts.net:8000", true), ServerAddress.parse("http://debian.tail1234.ts.net:8000"))
        assertEquals(Ok("http://127.0.0.1:8899", false), ServerAddress.parse("http://127.0.0.1:8899"))
        assertEquals(Rejected(Problem.PUBLIC_HTTP), ServerAddress.parse("http://example.org"))
        assertEquals(Rejected(Problem.PUBLIC_HTTP), ServerAddress.parse("http://100.128.0.1")) // outside 100.64/10
        assertEquals(Rejected(Problem.PUBLIC_HTTP), ServerAddress.parse("http://8.8.8.8:8000"))
    }

    @Test fun lanHttpNeedsExplicitConsent() {
        assertEquals(Rejected(Problem.LAN_HTTP_NEEDS_CONSENT), ServerAddress.parse("192.168.1.102:8000"))
        assertEquals(Ok("http://192.168.1.102:8000", false), ServerAddress.parse("192.168.1.102:8000", allowInsecureLan = true))
        assertEquals(Rejected(Problem.LAN_HTTP_NEEDS_CONSENT), ServerAddress.parse("http://debian.local:8000"))
        assertEquals(Rejected(Problem.LAN_HTTP_NEEDS_CONSENT), ServerAddress.parse("http://10.0.0.5"))
        assertEquals(Rejected(Problem.LAN_HTTP_NEEDS_CONSENT), ServerAddress.parse("http://172.20.1.1"))
    }

    @Test fun malformedAndDangerousInputRejected() {
        assertEquals(Rejected(Problem.EMPTY), ServerAddress.parse("  "))
        assertEquals(Rejected(Problem.CREDENTIALS_IN_URL), ServerAddress.parse("https://user:pw@example.org"))
        assertEquals(Rejected(Problem.UNSUPPORTED_SCHEME), ServerAddress.parse("ftp://example.org"))
        assertEquals(Rejected(Problem.INVALID), ServerAddress.parse("https://example.org/?x=1"))
        assertEquals(Rejected(Problem.INVALID), ServerAddress.parse("http://"))
        assertEquals(ServerAddress.HostKind.PUBLIC, ServerAddress.classify("100.64.1"))
    }

    @Test fun backoffIsJitteredExponentialAndCapped() {
        val r = Random(42)
        for (attempt in 0..30) {
            val d = Backoff.delayMs(attempt, r)
            val ceiling = minOf(Backoff.CAP_MS, Backoff.BASE_MS shl minOf(attempt, 20))
            assertTrue("attempt $attempt: $d", d in Backoff.FLOOR_MS..maxOf(Backoff.FLOOR_MS, ceiling))
        }
        // Jitter: many devices on attempt 5 do not retry at the same moment.
        val spread = (1..50).map { Backoff.delayMs(5, Random(it)) }.toSet()
        assertTrue(spread.size > 40)
        assertEquals(120_000L, Backoff.withRetryAfter(9_999, 120))
        assertEquals(9_999L, Backoff.withRetryAfter(9_999, null))
        assertEquals(Backoff.FLOOR_MS, Backoff.withRetryAfter(9_999, 1))
    }
}
