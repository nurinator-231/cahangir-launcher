package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

/**
 * Against a REAL CahangirAI backend (schema 5): this launcher signs the owner in, scans (parses) the QR payload of a
 * new device, inspects and approves it; the new device collects its credential with a signed claim. Skipped unless
 * -Pcahangir.testServer, -Pcahangir.testAdmin and -Pcahangir.testOwner=user:password are given.
 */
class OwnerApprovalIntegrationTest {
    private val server = System.getProperty("cahangir.testServer", "")
    private val admin = System.getProperty("cahangir.testAdmin", "")
    private val owner = System.getProperty("cahangir.testOwner", "")
    private val http = UrlConnectionTransport()
    private val b64 = Base64.getUrlEncoder().withoutPadding()

    private fun post(path: String, body: String): Pair<Int, JsonObject> {
        val r = http.execute(HttpRequest("POST", server + path, mapOf("Content-Type" to "application/json"), body))
        return r.code to (CahangirJson.parseToJsonElement(r.body) as JsonObject)
    }

    @Test fun launcherApprovesAQrPairingRequest() {
        assumeTrue("set -Pcahangir.testServer/-Admin/-Owner to run", server.isNotBlank() && admin.isNotBlank() && owner.contains(':'))
        val (user, pw) = owner.split(':', limit = 2)
        var token: String? = null
        val phone = CahangirApi(http, server) { token }
        token = phone.pair("it-launcher-${System.nanoTime()}", "Launcher IT", admin).token

        // The new device (e.g. Copilot): its own key, a pairing request, a QR payload.
        val keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val deviceId = "it-copilot-${System.nanoTime()}"
        val (code, created) = post("/api/pairing/requests", """{"device_id":"$deviceId","device_name":"IT PC","device_type":"desktop","app_id":"cahangir-copilot","public_key":"${b64.encodeToString(keys.public.encoded)}","scopes":["devices.read"]}""")
        assertEquals(200, code)
        val ref = PairingPayload.parse(created.str("qr_payload"))!!

        // Without the owner, the phone alone cannot approve.
        try { phone.pairingInspect(CahangirApi.OwnerSession("bogus", Long.MAX_VALUE), ref); error("must fail") } catch (e: ApiError) {
            assertEquals(ApprovalProblem.SIGN_IN_NEEDED, PairingApproval.problem(e))
        }
        try { phone.ownerLogin(user, "$pw-wrong", null, null); error("must fail") } catch (e: ApiError) {
            assertEquals(OwnerProblem.WRONG_CREDENTIALS, PairingApproval.ownerProblem(e))
        }
        val session = phone.ownerLogin(user, pw, null, null)
        val details = phone.pairingInspect(session, ref)
        assertEquals(deviceId, details.deviceId); assertEquals(listOf("devices.read"), details.scopes.map { it.scope })
        phone.pairingApprove(session, ref, listOf("devices.read"), "IT PC renamed")
        try { phone.pairingApprove(session, ref, listOf("devices.read"), null); error("second approval must fail") } catch (e: ApiError) {
            assertEquals(ApprovalProblem.ALREADY_DECIDED, PairingApproval.problem(e))
        }

        // The new device collects its credential exactly once.
        val ts = System.currentTimeMillis()
        val sig = Signature.getInstance("Ed25519").apply { initSign(keys.private); update("cahangir-pairing-claim:v1\n${ref.requestId}\n$ts".toByteArray()) }.sign()
        val (c2, claim) = post("/api/pairing/requests/${ref.requestId}/claim", """{"timestamp":$ts,"signature":"${b64.encodeToString(sig)}"}""")
        assertEquals(200, c2); assertEquals("approved", claim.str("status")); assertTrue(claim.str("api_token")!!.startsWith("cg_"))
        assertTrue(phone.devices().any { it.id == deviceId && it.name == "IT PC renamed" })
    }
}
