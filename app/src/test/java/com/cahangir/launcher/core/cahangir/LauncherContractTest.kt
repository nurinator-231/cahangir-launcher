package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Kotlin client must use exactly the endpoints and fields of the shared contract
 * (copied from CahangirAI docs/contract/launcher-contract.json, where backend tests check the
 * same file against the real FastAPI app). Drift on either side fails a test.
 */
class LauncherContractTest {
    private val contract = CahangirJson.parseToJsonElement(Res.text("contract/launcher-contract.json")) as JsonObject
    private val endpoints = (contract["endpoints"] as JsonArray).map { it as JsonObject }.associateBy { it.str("id")!! }

    private fun fields(ep: String, key: String) = ((endpoints[ep]!![key] as? JsonArray) ?: JsonArray(emptyList())).map { (it as JsonPrimitive).content }.toSet()

    @Test fun versionsAndRepositoryCopiesAgree() {
        assertEquals(1L, contract.long("version"))
        assertEquals(2L, contract.long("sync_protocol"))
        val doc = java.io.File("../docs/contract/launcher-contract.json")
        if (doc.exists()) assertEquals("docs copy differs from the test copy", Res.text("contract/launcher-contract.json"), doc.readText())
    }

    @Test fun clientPathsAreExactlyTheContractEndpoints() {
        assertEquals(endpoints.keys, CahangirApi.Paths.ALL.keys)
        for ((id, mp) in CahangirApi.Paths.ALL) {
            assertEquals(id, endpoints[id]!!.str("method"), mp.first)
            assertEquals(id, endpoints[id]!!.str("path"), mp.second)
        }
    }

    /** Captures every request the client makes and checks the body fields against the contract. */
    @Test fun requestBodiesUseOnlyContractFields() {
        val seen = mutableMapOf<String, HttpRequest>()
        val api = CahangirApi({ req ->
            val raw = req.url.removePrefix("http://100.64.0.1:8000").substringBefore('?')
            // Templated paths are recorded under their contract form.
            val path = raw.replace(Regex("^/api/pairing/requests/pr_[0-9a-f]{16}/claim$"), CahangirApi.Paths.PAIRING_CLAIM)
                .replace(Regex("^/api/pairing/invites/pi_[0-9a-f]{16}/cancel$"), CahangirApi.Paths.INVITE_CANCEL)
                .replace(Regex("^/api/pairing/invites/pi_[0-9a-f]{16}$"), CahangirApi.Paths.INVITE_STATUS)
                .replace(Regex("^/api/admin/devices/[^/]+/remove$"), CahangirApi.Paths.ADMIN_REMOVE)
            seen[req.method + " " + path] = req
            HttpResponse(200, when (path) {
                CahangirApi.Paths.PAIR -> """{"device_id":"d","api_token":"cg_x"}"""
                CahangirApi.Paths.AI_CHAT -> """{"text":"hi","provider":"groq","model":"m"}"""
                CahangirApi.Paths.DEVICES -> "[]"
                CahangirApi.Paths.ADMIN_DEVICES -> """[{"device_id":"d2","device_name":"PC","platform":"windows","status":"revoked","last_seen_at":1,"last_sync_at":0,"revoked_at":2}]"""
                CahangirApi.Paths.ADMIN_STATUS, CahangirApi.Paths.ADMIN_ELEVATE, CahangirApi.Paths.ADMIN_EXIT -> """{"admin":true,"admin_until":9999999999999,"mfa_enabled":false}"""
                CahangirApi.Paths.P2P_CREDENTIALS -> """{"mesh_key":"${"ab".repeat(32)}","key_id":1,"device_id":"d"}"""
                CahangirApi.Paths.SYNC -> """{"protocol":2,"server_rev":0,"has_more":false}"""
                CahangirApi.Paths.OWNER_LOGIN -> """{"owner_session":"os","session_id":"s","expires_at":9999999999999}"""
                CahangirApi.Paths.PAIRING_INSPECT -> """{"request_id":"pr_0123456789abcdef","device_id":"d2","requested_scopes":[],"expires_at":1}"""
                CahangirApi.Paths.PAIRING_APPROVE, CahangirApi.Paths.PAIRING_REJECT -> """{"request_id":"pr_0123456789abcdef","status":"approved"}"""
                CahangirApi.Paths.SOURCES -> "[]"
                CahangirApi.Paths.PAIRING_CREATE -> """{"request_id":"pr_0123456789abcdef","secret":"AbCdEfGhIjKlMnOpQrStUv","qr_payload":"cahangir://pair?v=1&r=pr_0123456789abcdef&s=AbCdEfGhIjKlMnOpQrStUv&f=0123456789abcdef","expires_at":1,"poll_interval_s":2,"fingerprint":"0123456789abcdef","fingerprint_short":"0123 4567 89AB CDEF"}"""
                CahangirApi.Paths.PAIRING_CLAIM -> """{"status":"pending","expires_at":1}"""
                CahangirApi.Paths.INVITE_CREATE -> """{"invite_id":"pi_0123456789abcdef","secret":"AbCdEfGhIjKlMnOpQrStUv","expires_at":1,"scopes":["sync"]}"""
                CahangirApi.Paths.INVITE_STATUS, CahangirApi.Paths.INVITE_CANCEL -> """{"invite_id":"pi_0123456789abcdef","status":"pending","expires_at":1}"""
                CahangirApi.Paths.INVITE_REDEEM -> """{"device_id":"d","device_name":"n","api_token":"cg_z","scopes":["sync"]}"""
                else -> """{"device_id":"d","api_token":"cg_y","api_contract":1,"sync_protocol":2,"schema_version":3,"server_version":"4","features":{}}"""
            })
        }, "http://100.64.0.1:8000") { "cg_token" }
        api.pair("d", "S25", "ABCD-EFGH")
        api.chat(listOf("user" to "hi"))
        api.devices(); api.p2pCredentials(); api.whoami(); api.capabilities(); api.rotateToken(); api.unpair()
        SyncEngine(LocalStore(MemoryDao()), api, "d").run()
        val owner = api.ownerLogin("owner", "pw", "123456", null)
        val ref = PairingPayload.parse("cahangir://pair?v=1&r=pr_0123456789abcdef&s=AbCdEfGhIjKlMnOpQrStUv&f=0123456789abcdef")!!
        api.pairingInspect(owner, ref); api.pairingApprove(owner, ref, listOf("devices.read"), "PC"); api.pairingReject(owner, ref)
        val join = api.pairingCreate("d", "S25", "0.1.0", "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE" + "A".repeat(88), SelfPairing.SCOPES)
        api.pairingClaim(join.requestId, 1L, "MEUCIQ" + "A".repeat(90))
        val invite = api.inviteCreate(owner)
        api.inviteStatus(owner, invite.inviteId); api.inviteCancel(owner, invite.inviteId)
        assertTrue(api.adminElevate(owner, "pw", "ABCDE-FGHJK").admin); api.adminStatus(owner); api.adminExit(owner)
        val registry = api.adminDevices(owner)
        assertTrue(registry.single().revoked)
        api.removeDevice(owner, "d2")
        val signer = object : DeviceSigner { override val publicKey = "MFkw" + "A".repeat(120); override fun sign(message: ByteArray) = "MEUCIQ" + "A".repeat(90) }
        api.inviteRedeem(JoinLink.parse(JoinLink.build("http://100.64.0.1:8000", false, invite.inviteId, invite.secret))!!, "d", "S25", "0.1.0", signer)
        api.command("Sabah saat 10-da görüş", "voice", "cmd_1", "Asia/Baku", 1L)
        api.availability("2026-12-10", 7); api.planningSettings()
        api.updatePlanningSettings(null, jsonObjectOf("default" to listOf("08:00", "22:00")), null)
        api.sources(); api.addTextSource("text", ""); api.addFileSource("a.png", "AAAA", "timetable")
        api.confirmSource("src_1", kotlinx.serialization.json.JsonArray(emptyList())); api.rejectSource("src_1")
        api.confirmTimetable("T", kotlinx.serialization.json.JsonArray(emptyList()), "2027-02-15", null)
        api.smartToday("2026-12-13", "Asia/Baku"); api.smartAsk("Fizika nə vaxtdır?", "text", "cmd_2", "Asia/Baku")
        api.smartTeach("dərs", "cədvəl", "alias"); api.smartWorkHours(listOf(1, 2, 3, 4, 5), "09:00", "18:00", "İş", "Asia/Baku")
        api.smartDayOverride("2026-12-14", "until", "15:00", null, "work", "Asia/Baku")
        for ((id, mp) in CahangirApi.Paths.ALL) {
            if (id == "health") continue // used by the status page only through capabilities/whoami
            val req = seen[mp.first + " " + mp.second] ?: error("client never called $id")
            assertEquals(id, mp.first, req.method)
            val body = req.body?.let { CahangirJson.parseToJsonElement(it) as JsonObject } ?: JsonObject(emptyMap())
            assertTrue("$id sends ${body.keys - fields(id, "request")}", fields(id, "request").containsAll(body.keys))
            val auth = endpoints[id]!!.str("auth")
            assertEquals("$id auth", auth == "device" || auth == "owner", req.headers["Authorization"] == "Bearer cg_token")
            assertEquals("$id owner session", auth == "owner", req.headers["X-Owner-Session"] == "os")
            if (auth == "none" || auth == "device_key") assertTrue("$id sends no credential", req.headers.keys.none { it == "Authorization" || it == "X-Admin-Token" })
        }
        assertTrue("pairing code is sent in the body, not as admin token", seen["POST " + CahangirApi.Paths.PAIR]!!.headers["X-Admin-Token"] == null)
    }

    @Test fun adminTokenFallbackUsesHeaderNeverBody() {
        var req: HttpRequest? = null
        CahangirApi({ r -> req = r; HttpResponse(200, """{"device_id":"d","api_token":"cg_x"}""") }, "https://x.ts.net") { null }
            .pair("d", "S25", "a-long-admin-token-value")
        assertEquals("a-long-admin-token-value", req!!.headers["X-Admin-Token"])
        assertTrue(!req!!.body!!.contains("a-long-admin-token-value"))
    }

    @Test fun storedEntityFieldsAreInTheContract() {
        val entities = contract["entities"] as JsonObject
        assertEquals((LocalStore.SYNCED + LocalStore.READ_ONLY).toSet(), entities.keys)
        assertEquals(LocalStore.SYNCED + LocalStore.READ_ONLY, SyncEngine.PULLED)
        val reminders = (entities["reminders"] as JsonArray).map { (it as JsonPrimitive).content }
        assertTrue("notify_devices" in reminders)
    }

    @Test fun errorCodesMapToTheContract() {
        fun err(code: Int, body: String): ApiError = try {
            CahangirApi({ HttpResponse(code, body, 7) }, "https://x") { "t" }.whoami(); error("no error")
        } catch (e: ApiError) { e }
        assertTrue(err(401, "{}") is ApiError.Unauthorized)
        assertTrue(err(403, """{"detail":"Device access has been revoked."}""") is ApiError.Forbidden)
        assertEquals(7L, (err(429, "{}") as ApiError.RateLimited).retryAfterSeconds)
        assertTrue(err(503, """{"detail":{"error":"ai_unavailable","message":"All enabled free AI providers are unavailable right now."}}""") is ApiError.AiUnavailable)
        // 403 about admin mode is never "this device was revoked" (that would wipe the pairing).
        val notAdmin = err(403, """{"detail":{"error":"admin_required","message":"Turn on admin mode first."}}""")
        assertTrue(notAdmin is ApiError.Admin && !notAdmin.authLost)
        assertEquals(AdminProblem.ADMIN_ENDED, AdminMode.problem(notAdmin))
        assertEquals(AdminProblem.WRONG_PROOF, AdminMode.problem(err(403, """{"detail":{"error":"admin_proof_failed","message":"x"}}""")))
        assertEquals(AdminProblem.OWN_DEVICE, AdminMode.problem(err(409, """{"detail":{"error":"own_device","message":"x"}}""")))
        assertEquals(AdminProblem.NOT_FOUND, AdminMode.problem(err(404, """{"detail":{"error":"not_found","message":"x"}}""")))
        assertEquals(AdminProblem.OLD_SERVER, AdminMode.problem(err(404, """{"detail":"Not Found"}""")))
        assertEquals(AdminProblem.NOT_PAIRED, AdminMode.problem(err(403, """{"detail":"Device access has been revoked."}""")))
        assertTrue(err(413, "{}") is ApiError.Rejected)
        assertTrue(err(502, "") is ApiError.Server)
    }
}
