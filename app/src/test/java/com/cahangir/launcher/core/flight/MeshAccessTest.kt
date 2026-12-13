package com.cahangir.launcher.core.flight

import com.cahangir.launcher.core.cahangir.CahangirApi
import com.cahangir.launcher.core.cahangir.HttpResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshAccessTest {
    private val key = "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff"

    @Test fun signatureMatchesCopilotAndDesktopFormat() {
        // Same vector as Copilot tests/test_mesh.py: HMAC-SHA256(key, "POST\n/p2p/clipboard\n1000\nn1\n" + sha256("{}")).
        val expected = javax.crypto.Mac.getInstance("HmacSHA256").run {
            init(javax.crypto.spec.SecretKeySpec(key.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), "HmacSHA256"))
            val body = java.security.MessageDigest.getInstance("SHA-256").digest("{}".toByteArray()).joinToString("") { "%02x".format(it) }
            doFinal("POST\n/p2p/clipboard\n1000\nn1\n$body".toByteArray()).joinToString("") { "%02x".format(it) }
        }
        assertEquals(expected, MeshSigner.signature(key, "post", "/p2p/clipboard", 1000, "n1", "{}".toByteArray()))
    }

    @Test fun headersSignThePathWithoutQuery() {
        val h = MeshSigner.headers(key, "phone-1", "GET", "/api/v1/scanner/snapshot?history=240", 5000, nonce = "n2")
        assertEquals("phone-1", h["X-Cahangir-Device"]); assertEquals("5000", h["X-Cahangir-Ts"]); assertEquals("n2", h["X-Cahangir-Nonce"])
        assertEquals(MeshSigner.signature(key, "GET", "/api/v1/scanner/snapshot", 5000, "n2"), h["X-Cahangir-Sig"])
        assertTrue(MeshSigner.newNonce() != MeshSigner.newNonce())
    }

    @Test fun copilotApiSendsSignatureOnlyWithoutToken() {
        var seen: Map<String, String> = emptyMap()
        val health = """{"api_version":1,"ok":true,"service":"cahangir-copilot","version":"0.4.0","auth":{"required":true,"paired":true,"cahangir_mesh":true}}"""
        val api = CopilotApi({ r -> seen = r.headers; HttpResponse(200, health) }, "http://100.100.44.111:8765", { null }, signer = { m, p -> MeshSigner.headers(key, "me", m, p, 1) })
        val h = api.health()
        assertTrue(h.paired && h.cahangirMesh)
        assertTrue("X-Cahangir-Sig" in seen && "Authorization" !in seen)
        CopilotApi({ r -> seen = r.headers; HttpResponse(200, health) }, "http://x:1", { "tok" }, signer = { m, p -> MeshSigner.headers(key, "me", m, p, 1) }).health()
        assertTrue("Authorization" in seen && "X-Cahangir-Sig" !in seen)
    }

    private fun dev(id: String, platform: String, hosts: List<String>, port: Int = 8765, seen: Long = 0, app: String = "") =
        CahangirApi.Device(id, "PC $id", platform, seen, 0, app, hosts, port)

    @Test fun discoveryKeepsCopilotsWithPrivateAddressesTailscaleFirst() {
        val devices = listOf(
            dev("me", "android-launcher", listOf("100.64.0.9")),
            dev("old", "windows-copilot", listOf("192.168.1.5"), seen = 1),
            dev("new", "windows", listOf("192.168.1.20", "100.100.44.111", "8.8.8.8"), seen = 9, app = "cahangir-copilot"),
            dev("desk", "windows", listOf("192.168.1.30"), port = 8767),
            dev("silent", "windows-copilot", emptyList()),
        )
        val c = CopilotDiscovery.candidates(devices, "me")
        assertEquals(listOf("http://100.100.44.111:8765", "http://192.168.1.20:8765", "http://192.168.1.5:8765"), c.map { it.baseUrl })
        assertTrue(c.first().encrypted)
        assertEquals(listOf("silent"), CopilotDiscovery.silent(devices, "me").map { it.id })
    }

    private val mesh = CahangirApi.MeshCredentials(key, 2, "me")
    private fun health(paired: Boolean, meshOn: Boolean) = Health(true, "cahangir-copilot", "0.4.0", true, paired, null, meshOn)

    @Test fun connectPicksFirstAddressThatAcceptsTheKey() {
        val ready = ServerView.Ready(mesh, listOf(dev("pc", "windows-copilot", listOf("100.100.44.111", "192.168.1.20"))))
        val tried = mutableListOf<String>()
        val o = MeshConnect.choose(ready, "me") { c ->
            tried += c.baseUrl
            if (c.encrypted) throw CopilotError.Unreachable("timeout") else health(paired = true, meshOn = true)
        }
        assertTrue(o is MeshConnect.Outcome.Found)
        assertEquals("http://192.168.1.20:8765", (o as MeshConnect.Outcome.Found).candidate.baseUrl)
        assertEquals(2, tried.size)
    }

    @Test fun connectExplainsWhatIsMissing() {
        assertEquals(MeshConnect.Outcome.NotPaired, MeshConnect.choose(ServerView.NotPaired, null) { error("no probe") })
        assertEquals(MeshConnect.Outcome.NoMeshAccess, MeshConnect.choose(ServerView.NoMeshAccess, null) { error("no probe") })
        assertEquals(MeshConnect.Outcome.NoCopilot, MeshConnect.choose(ServerView.Ready(mesh, emptyList()), "me") { error("no probe") })
        val silent = ServerView.Ready(mesh, listOf(dev("pc", "windows-copilot", emptyList())))
        assertEquals(MeshConnect.Outcome.NoAddress("PC pc"), MeshConnect.choose(silent, "me") { error("no probe") })
        val one = ServerView.Ready(mesh, listOf(dev("pc", "windows-copilot", listOf("192.168.1.20"))))
        assertEquals(MeshConnect.Outcome.NotUpdated("PC pc"), MeshConnect.choose(one, "me") { health(false, false) })
        assertEquals(MeshConnect.Outcome.KeyMismatch("PC pc"), MeshConnect.choose(one, "me") { health(false, true) })
        assertEquals(MeshConnect.Outcome.Unreachable("PC pc"), MeshConnect.choose(one, "me") { throw CopilotError.Unreachable("x") })
    }

    @Test fun devicesParseAddressesAndToleratesOldServers() {
        val body = """[{"device_id":"pc","device_name":"PC","created_at":1,"last_seen_at":5,"is_revoked":0,"platform":"windows-copilot","app_version":"0.4.0",
            "p2p_hosts":["100.100.44.111"],"p2p_port":8765,"last_sync_at":0,"app_id":"cahangir-copilot"},
            {"device_id":"old","device_name":"Old","created_at":1,"last_seen_at":1,"is_revoked":0}]"""
        val list = CahangirApi({ HttpResponse(200, body) }, "https://x") { "t" }.devices()
        assertEquals(listOf("100.100.44.111"), list[0].p2pHosts); assertEquals(8765, list[0].p2pPort); assertEquals("cahangir-copilot", list[0].appId)
        assertEquals(emptyList<String>(), list[1].p2pHosts); assertEquals(0, list[1].p2pPort)
    }

    @Test fun meshCredentialsAreChecked() {
        val ok = CahangirApi({ HttpResponse(200, """{"mesh_key":"${key.uppercase()}","key_id":3,"device_id":"me"}""") }, "https://x") { "t" }.p2pCredentials()
        assertEquals(key, ok.key); assertEquals(3L, ok.keyId)
        assertTrue(!ok.toString().contains(key))
        val bad = runCatching { CahangirApi({ HttpResponse(200, """{"mesh_key":"short","device_id":"me"}""") }, "https://x") { "t" }.p2pCredentials() }
        assertNull(bad.getOrNull())
    }
}
