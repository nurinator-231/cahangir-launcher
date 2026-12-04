package com.cahangir.launcher.core.cahangir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingApprovalTest {
    private fun err(code: Int, body: String): ApiError = try {
        CahangirApi({ HttpResponse(code, body) }, "https://x") { "t" }.pairingInspect(CahangirApi.OwnerSession("s", Long.MAX_VALUE), PairingRef("pr_0123456789abcdef", "x".repeat(22), null))
        error("no error")
    } catch (e: ApiError) { e }

    private fun detail(error: String) = """{"detail":{"error":"$error","message":"m"}}"""

    @Test fun ownerErrorsNeverLookLikeALostDeviceCredential() {
        for (code in listOf("session_required", "invalid_credentials", "mfa_required", "mfa_invalid")) {
            val e = err(401, detail(code))
            assertTrue(e is ApiError.Owner)
            assertFalse("$code must not unpair the phone", e.authLost)
        }
        // A 401 without an owner error code is the device token itself: re-pairing needed.
        assertTrue(err(401, """{"detail":"Invalid or unknown device token."}""").authLost)
    }

    @Test fun serverAnswersMapToScreens() {
        assertEquals(ApprovalProblem.SIGN_IN_NEEDED, PairingApproval.problem(err(401, detail("session_required"))))
        assertEquals(ApprovalProblem.EXPIRED, PairingApproval.problem(err(410, detail("expired"))))
        assertEquals(ApprovalProblem.INVALID, PairingApproval.problem(err(404, detail("invalid_challenge"))))
        assertEquals(ApprovalProblem.OLD_SERVER, PairingApproval.problem(err(404, """{"detail":"Not Found"}""")))
        assertEquals(ApprovalProblem.ALREADY_DECIDED, PairingApproval.problem(err(409, detail("already_decided"))))
        assertEquals(ApprovalProblem.FINGERPRINT_MISMATCH, PairingApproval.problem(err(409, detail("fingerprint_mismatch"))))
        assertEquals(ApprovalProblem.THROTTLED, PairingApproval.problem(err(429, detail("rate_limited"))))
        assertEquals(ApprovalProblem.NOT_PAIRED, PairingApproval.problem(err(403, """{"detail":"Device access has been revoked."}""")))
        assertEquals(ApprovalProblem.OFFLINE, PairingApproval.problem(ApiError.Network(java.io.IOException("x"))))
        assertEquals(OwnerProblem.MFA_REQUIRED, PairingApproval.ownerProblem(err(401, detail("mfa_required"))))
        assertEquals(OwnerProblem.WRONG_CODE, PairingApproval.ownerProblem(err(401, detail("mfa_invalid"))))
        assertEquals(OwnerProblem.WRONG_CREDENTIALS, PairingApproval.ownerProblem(err(401, detail("invalid_credentials"))))
    }

    @Test fun onlyRequestedScopesCanBeGranted() {
        assertEquals(listOf("devices.read"), PairingApproval.grantable(listOf("devices.read", "sync"), setOf("devices.read", "ai", "p2p")))
        assertEquals(emptyList<String>(), PairingApproval.grantable(listOf("sync"), emptySet()))
    }

    @Test fun parsesInspectDetails() {
        val body = """{"request_id":"pr_0123456789abcdef","status":"pending","device_id":"copilot-1","device_name":"PC","device_type":"desktop",
            "app_id":"cahangir-copilot","app_version":"0.3.0","platform":"windows-copilot","key_alg":"ed25519","fingerprint":"ab","fingerprint_short":"ABCD 0123 4567 89AB",
            "requested_scopes":[{"scope":"devices.read","description":"See the list of your devices"}],"created_at":1,"expires_at":2,"requester_ip":"10.0.0.2",
            "existing_device":{"device_id":"copilot-1","device_name":"Old PC","revoked":false,"same_key":true}}"""
        var sent: HttpRequest? = null
        val d = CahangirApi({ sent = it; HttpResponse(200, body) }, "https://x") { "dev" }
            .pairingInspect(CahangirApi.OwnerSession("own", Long.MAX_VALUE), PairingRef("pr_0123456789abcdef", "S".repeat(22), "0123456789abcdef"))
        assertEquals("PC", d.deviceName); assertEquals(listOf("devices.read"), d.scopes.map { it.scope })
        assertEquals(CahangirApi.ExistingDevice("copilot-1", "Old PC", false, true), d.existing)
        assertEquals("Bearer dev", sent!!.headers["Authorization"]); assertEquals("own", sent!!.headers["X-Owner-Session"])
        assertFalse("secret never in the URL", sent!!.url.contains("SSSS"))
    }
}

class PairingApprovalHeaderTest {
    @Test fun ownerErrorFromHeaderWhenTheBodyIsLost() {
        val e = try {
            CahangirApi({ HttpResponse(401, "", errorCode = "session_required") }, "https://x") { "t" }
                .pairingReject(CahangirApi.OwnerSession("s", Long.MAX_VALUE), PairingRef("pr_0123456789abcdef", "x".repeat(22), null))
            error("no error")
        } catch (e: ApiError) { e }
        assertTrue(e is ApiError.Owner)
        assertFalse(e.authLost)
    }
}
