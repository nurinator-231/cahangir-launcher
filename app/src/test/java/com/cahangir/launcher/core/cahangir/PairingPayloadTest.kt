package com.cahangir.launcher.core.cahangir

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The QR payload rules are shared with CahangirAI (Python) and the portal (TypeScript): same examples, same answers. */
class PairingPayloadTest {
    private val spec = (CahangirJson.parseToJsonElement(Res.text("contract/launcher-contract.json")) as JsonObject)["pairing_payload"] as JsonObject
    private fun list(key: String) = (spec[key] as JsonArray).map { (it as JsonPrimitive).content }

    @Test fun acceptsEveryValidContractExample() { list("valid").forEach { assertNotNull(it, PairingPayload.parse(it)) } }

    @Test fun rejectsEveryInvalidContractExample() { list("invalid").forEach { assertNull(it, PairingPayload.parse(it)) } }

    @Test fun extractsTheReference() {
        val r = PairingPayload.parse(" cahangir://pair?v=1&r=pr_0123456789abcdef&s=AbCdEfGhIjKlMnOpQrStUv&f=0123456789abcdef\n")!!
        assertEquals(PairingRef("pr_0123456789abcdef", "AbCdEfGhIjKlMnOpQrStUv", "0123456789abcdef"), r)
        assertNull(PairingPayload.parse("cahangir://pair?v=1&r=pr_0123456789abcdef&r=pr_fedcba9876543210&s=AbCdEfGhIjKlMnOpQrStUv"))
        assertNull(PairingPayload.parse(null))
    }

    @Test fun neverPrintsTheSecret() {
        val r = PairingPayload.parse("cahangir://pair?v=1&r=pr_0123456789abcdef&s=AbCdEfGhIjKlMnOpQrStUv")!!
        assertFalse(r.toString().contains(r.secret))
        assertFalse(CahangirApi.OwnerSession("secret-session", 1).toString().contains("secret-session"))
    }
}
