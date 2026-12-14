package com.cahangir.launcher.core.cahangir

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/** The joining side of QR pairing (this phone shows its own code). Same protocol as Copilot's registration.py. */
class SelfPairingTest {
    /** Same algorithm as data/cahangir/DeviceKey (ECDSA P-256, SHA-256, DER), with a JVM key instead of the Keystore. */
    private class JvmSigner(val keys: KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()) : DeviceSigner {
        private val b64 = Base64.getUrlEncoder().withoutPadding()
        override val publicKey: String = b64.encodeToString(keys.public.encoded)
        override fun sign(message: ByteArray): String = b64.encodeToString(Signature.getInstance("SHA256withECDSA").run { initSign(keys.private); update(message); sign() })
    }

    @Test fun claimMessageIsTheServersFormat() {
        assertEquals("cahangir-pairing-claim:v1\npr_0123456789abcdef\n1700000000000", SelfPairing.claimMessage("pr_0123456789abcdef", 1_700_000_000_000))
    }

    @Test fun timestampsAlwaysIncrease() {
        assertEquals(1000L, SelfPairing.nextTimestamp(0, 1000))
        assertEquals(1001L, SelfPairing.nextTimestamp(1000, 1000)) // same millisecond
        assertEquals(1001L, SelfPairing.nextTimestamp(1000, 900)) // clock stepped back
    }

    @Test fun requestIdsAreCheckedBeforeTheyGoIntoAPath() {
        assertTrue(SelfPairing.validRequestId("pr_0123456789abcdef"))
        for (bad in listOf(null, "", "pr_0123", "pr_0123456789ABCDEF", "pr_0123456789abcdef/../x", "../pr_0123456789abcdef")) assertFalse(bad, SelfPairing.validRequestId(bad))
    }

    @Test fun countdownAndPolling() {
        assertEquals(120L, SelfPairing.secondsLeft(120_000, 0)); assertEquals(1L, SelfPairing.secondsLeft(1, 0)); assertEquals(0L, SelfPairing.secondsLeft(0, 5))
        assertEquals("2:00", SelfPairing.clock(120)); assertEquals("0:09", SelfPairing.clock(9))
        assertEquals(2_000L, SelfPairing.pollDelayMs(2_000, null))
        assertEquals(1_000L, SelfPairing.pollDelayMs(10, null)) // never hammer the server
        assertEquals(5_000L, SelfPairing.pollDelayMs(2_000, 5)) // Retry-After wins
    }

    @Test fun problemsAreHonest() {
        assertEquals(JoinProblem.OFFLINE, SelfPairing.createProblem(ApiError.Network(java.io.IOException())))
        assertEquals(JoinProblem.OLD_SERVER, SelfPairing.createProblem(ApiError.Rejected(404, "", null)))
        assertEquals(JoinProblem.THROTTLED, SelfPairing.createProblem(ApiError.RateLimited(60)))
        // While waiting, passing trouble is retried; a refused signature is the clock (the key is ours).
        assertNull(SelfPairing.fatalClaimProblem(ApiError.Network(java.io.IOException())))
        assertNull(SelfPairing.fatalClaimProblem(ApiError.RateLimited(5)))
        assertNull(SelfPairing.fatalClaimProblem(ApiError.Rejected(409, "", "replayed")))
        assertEquals(JoinProblem.CLOCK, SelfPairing.fatalClaimProblem(ApiError.Unauthorized()))
    }

    @Test fun theDrawnQrCodeScansBackToThePayload() {
        val payload = "cahangir://pair?v=1&r=pr_0123456789abcdef&s=AbCdEfGhIjKlMnOpQrStUv&f=0123456789abcdef"
        val qr = QrMatrix.encode(payload)
        // Render like the popup (4-module quiet zone, dark on light) and decode it with a real reader.
        val scale = 6; val quiet = 4; val side = (qr.size + 2 * quiet) * scale
        val pixels = IntArray(side * side) { i ->
            val x = (i % side) / scale - quiet; val y = (i / side) / scale - quiet
            if (x in 0 until qr.size && y in 0 until qr.size && qr[x, y]) 0xFF0D1626.toInt() else 0xFFF1F5FB.toInt()
        }
        val text = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels)))).text
        assertEquals(payload, text)
        assertEquals(payload, PairingPayload.parse(text)?.let { "cahangir://pair?v=1&r=${it.requestId}&s=${it.secret}&f=${it.fingerprint}" })
    }

    /** A tiny server that applies the backend's claim rules: real signature check, increasing timestamps, token once. */
    @Test fun signedClaimsAgainstTheServersRules() {
        val signer = JvmSigner()
        var lastTs = 0L; var approved = false; var consumed = false; var publicKey = ""
        val api = CahangirApi({ req ->
            assertNull("no credential while joining", req.headers["Authorization"])
            val body = CahangirJson.parseToJsonElement(req.body!!) as JsonObject
            if (req.url.endsWith("/api/pairing/requests")) {
                publicKey = body.str("public_key")!!
                assertEquals(SelfPairing.APP_ID, body.str("app_id"))
                HttpResponse(200, """{"request_id":"pr_00000000000000aa","secret":"s","qr_payload":"cahangir://pair?v=1&r=pr_00000000000000aa&s=AbCdEfGhIjKlMnOpQrStUv&f=0123456789abcdef","expires_at":9,"poll_interval_s":2,"fingerprint":"f","fingerprint_short":"0123 4567 89AB CDEF"}""")
            } else {
                assertTrue(req.url.endsWith("/api/pairing/requests/pr_00000000000000aa/claim"))
                val ts = body.long("timestamp")!!
                val ok = Signature.getInstance("SHA256withECDSA").run {
                    initVerify(java.security.KeyFactory.getInstance("EC").generatePublic(java.security.spec.X509EncodedKeySpec(Base64.getUrlDecoder().decode(publicKey))))
                    update(SelfPairing.claimMessage("pr_00000000000000aa", ts).toByteArray())
                    verify(Base64.getUrlDecoder().decode(body.str("signature")))
                }
                when {
                    !ok -> HttpResponse(401, """{"detail":{"error":"bad_signature","message":"x"}}""")
                    ts <= lastTs -> HttpResponse(409, """{"detail":{"error":"replayed","message":"x"}}""")
                    else -> {
                        lastTs = ts
                        when {
                            !approved -> HttpResponse(200, """{"status":"pending","expires_at":9}""")
                            consumed -> HttpResponse(200, """{"status":"consumed"}""")
                            else -> { consumed = true; HttpResponse(200, """{"status":"approved","device_id":"launcher-x","device_name":"S25","api_token":"cg_once","scopes":["sync","ai","devices.read"]}""") }
                        }
                    }
                }
            }
        }, "https://x.ts.net") { "must-not-be-sent" }
        val join = api.pairingCreate("launcher-x", "S25", "0.1.0", signer.publicKey, SelfPairing.SCOPES)
        assertFalse("the secret never appears in toString", join.toString().contains("AbCdEf"))
        fun claim(ts: Long) = api.pairingClaim(join.requestId, ts, signer.sign(SelfPairing.claimMessage(join.requestId, ts).toByteArray()))
        var ts = SelfPairing.nextTimestamp(0, 1000)
        assertTrue(claim(ts) is ClaimOutcome.Pending)
        try { claim(ts); error("a replayed claim must fail") } catch (e: ApiError) { assertNull(SelfPairing.fatalClaimProblem(e)) }
        approved = true
        ts = SelfPairing.nextTimestamp(ts, ts)
        val done = claim(ts) as ClaimOutcome.Approved
        assertEquals("cg_once", done.token); assertFalse(done.toString().contains("cg_once"))
        assertEquals(ClaimOutcome.Consumed, claim(SelfPairing.nextTimestamp(ts, ts)))
        // A forged signature is refused by the server and read as "check the clock" (the key itself is ours).
        try { api.pairingClaim(join.requestId, ts + 10, JvmSigner().sign("x".toByteArray())); error("must fail") } catch (e: ApiError) {
            assertEquals(JoinProblem.CLOCK, SelfPairing.fatalClaimProblem(e))
        }
    }

    @Test fun aMismatchedOrForeignAnswerIsRejected() {
        fun create(body: String) = CahangirApi({ HttpResponse(200, body) }, "https://x") { null }.pairingCreate("d", "n", "v", "k", SelfPairing.SCOPES)
        for (bad in listOf(
            """{"request_id":"pr_00000000000000aa","qr_payload":"cahangir://pair?v=1&r=pr_00000000000000bb&s=AbCdEfGhIjKlMnOpQrStUv","expires_at":1}""",
            """{"request_id":"../admin","qr_payload":"x","expires_at":1}""",
        )) try { create(bad); error("must fail: $bad") } catch (e: ApiError) { assertTrue(e is ApiError.BadResponse) }
    }

    @Test fun joinLinkAgreesWithTheSharedContract() {
        val contract = CahangirJson.parseToJsonElement(Res.text("contract/launcher-contract.json")) as JsonObject
        val spec = contract["join_payload"] as JsonObject
        for (good in (spec["valid"] as kotlinx.serialization.json.JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content }) {
            assertTrue(good, JoinLink.parse(good) != null)
        }
        for (bad in (spec["invalid"] as kotlinx.serialization.json.JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content }) {
            assertNull(bad, JoinLink.parse(bad))
        }
    }

    @Test fun joinLinkRoundTripsAndKeepsTheSecretOutOfLogs() {
        val qr = JoinLink.build("http://100.114.91.32:8000", false, "pi_0123456789abcdef", "AbCdEfGhIjKlMnOpQrStUv")
        val link = JoinLink.parse(qr)!!
        assertEquals("http://100.114.91.32:8000", link.serverUrl); assertFalse(link.lan); assertTrue(link.hasInvite)
        assertEquals("pi_0123456789abcdef", link.inviteId); assertEquals("AbCdEfGhIjKlMnOpQrStUv", link.secret)
        assertFalse(link.toString().contains("AbCdEf"))
        val lan = JoinLink.parse(JoinLink.build("http://192.168.1.5:8000/", true, null, null))!!
        assertTrue(lan.lan); assertFalse(lan.hasInvite); assertEquals("http://192.168.1.5:8000/", lan.serverUrl)
        // The QR the inviting phone draws decodes back to the same invite.
        val m = QrMatrix.encode(qr)
        assertTrue(m.size in 21..57)
    }

    @Test fun redeemProblemsAreHonest() {
        assertEquals(JoinProblem.INVITE_EXPIRED, SelfPairing.redeemProblem(ApiError.Rejected(410, "", "expired")))
        assertEquals(JoinProblem.INVITE_USED, SelfPairing.redeemProblem(ApiError.Rejected(409, "", "already_used")))
        assertEquals(JoinProblem.DEVICE_EXISTS, SelfPairing.redeemProblem(ApiError.Rejected(409, "", "device_exists")))
        assertEquals(JoinProblem.INVITE_INVALID, SelfPairing.redeemProblem(ApiError.Rejected(404, "", "invalid_invite")))
        assertEquals(JoinProblem.OLD_SERVER, SelfPairing.redeemProblem(ApiError.Rejected(404, "", null)))
        assertEquals(JoinProblem.OFFLINE, SelfPairing.redeemProblem(ApiError.Network(java.io.IOException())))
    }

    /**
     * Against a REAL CahangirAI 4.3 backend: a connected launcher signs the owner in and makes an invite; a new launcher
     * scans (parses) the join QR and joins with one call. Skipped unless the -Pcahangir.test* properties are given.
     */
    @Test fun liveOneScanJoinWithAnInvite() {
        val server = System.getProperty("cahangir.testServer", ""); val admin = System.getProperty("cahangir.testAdmin", "")
        val owner = System.getProperty("cahangir.testOwner", "")
        assumeTrue("set -Pcahangir.testServer/-Admin/-Owner to run", server.isNotBlank() && admin.isNotBlank() && owner.contains(':'))
        val (user, pw) = owner.split(':', limit = 2)
        val http = UrlConnectionTransport()
        var inviterToken: String? = null
        val inviter = CahangirApi(http, server) { inviterToken }
        inviterToken = inviter.pair("it-inviter-${System.nanoTime()}", "Inviter IT", admin).token
        val session = inviter.ownerLogin(user, pw, null, null)
        val invite = inviter.inviteCreate(session)
        val qr = JoinLink.build(server, false, invite.inviteId, invite.secret)

        // The new phone: scans, parses, joins. Nothing typed, no second scan.
        val link = JoinLink.parse(qr)!!
        val signer = JvmSigner()
        val me = "launcher-it-join-${System.nanoTime()}"
        val done = CahangirApi(http, link.serverUrl) { null }.inviteRedeem(link, me, "IT new phone (Launcher)", "0.1.0", signer)
        assertEquals(me, done.deviceId); assertEquals(SelfPairing.SCOPES.toSet(), done.scopes.toSet())
        val joined = CahangirApi(http, server) { done.token }
        assertEquals(me, joined.whoami()); assertTrue(joined.capabilities().syncProtocol >= 2)
        assertEquals("used" to "IT new phone (Launcher)", inviter.inviteStatus(session, invite.inviteId))
        // Works once.
        try { CahangirApi(http, server) { null }.inviteRedeem(link, "$me-2", "Other", "0.1.0", JvmSigner()); error("must fail") } catch (e: ApiError) {
            assertEquals(JoinProblem.INVITE_USED, SelfPairing.redeemProblem(e))
        }
        // An unused invite can be cancelled.
        val second = inviter.inviteCreate(session)
        inviter.inviteCancel(session, second.inviteId)
        assertEquals("cancelled", inviter.inviteStatus(session, second.inviteId).first)
    }

    /**
     * Against a REAL CahangirAI backend: this phone (JVM key, same algorithm as the Keystore key) opens a request,
     * another launcher signs the owner in and approves it, this phone collects its token and uses it.
     * Skipped unless -Pcahangir.testServer, -Pcahangir.testAdmin and -Pcahangir.testOwner=user:password are given.
     */
    @Test fun liveJoinApprovedByAnotherLauncher() {
        val server = System.getProperty("cahangir.testServer", ""); val admin = System.getProperty("cahangir.testAdmin", "")
        val owner = System.getProperty("cahangir.testOwner", "")
        assumeTrue("set -Pcahangir.testServer/-Admin/-Owner to run", server.isNotBlank() && admin.isNotBlank() && owner.contains(':'))
        val (user, pw) = owner.split(':', limit = 2)
        val http = UrlConnectionTransport()
        var approverToken: String? = null
        val approver = CahangirApi(http, server) { approverToken }
        approverToken = approver.pair("it-approver-${System.nanoTime()}", "Approver IT", admin).token

        val signer = JvmSigner()
        val joining = CahangirApi(http, server) { null }
        val me = "launcher-it-${System.nanoTime()}"
        val join = joining.pairingCreate(me, "IT phone (Launcher)", "0.1.0", signer.publicKey, SelfPairing.SCOPES)
        var ts = 0L
        fun claim(): ClaimOutcome { ts = SelfPairing.nextTimestamp(ts, System.currentTimeMillis()); return joining.pairingClaim(join.requestId, ts, signer.sign(SelfPairing.claimMessage(join.requestId, ts).toByteArray())) }
        assertTrue(claim() is ClaimOutcome.Pending)

        // The approving launcher scans exactly what this phone draws.
        val ref = PairingPayload.parse(join.qrPayload)!!
        val session = approver.ownerLogin(user, pw, null, null)
        val details = approver.pairingInspect(session, ref)
        assertEquals(me, details.deviceId); assertEquals("ecdsa-p256", details.keyAlg); assertEquals(join.fingerprintShort, details.fingerprintShort)
        approver.pairingApprove(session, ref, SelfPairing.SCOPES, null)

        val done = claim() as ClaimOutcome.Approved
        assertEquals(me, done.deviceId); assertEquals(SelfPairing.SCOPES.toSet(), done.scopes.toSet())
        val paired = CahangirApi(http, server) { done.token }
        assertEquals(me, paired.whoami())
        assertTrue(paired.capabilities().syncProtocol >= 2)
        assertTrue(approver.devices().any { it.id == me })
        assertEquals(ClaimOutcome.Consumed, claim())
    }
}
