package com.afreon.vlocator.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProtocolTest {

    private fun pair(): Pair<PairKeys, PairKeys> {
        val a = Crypto.generateKeyPair()
        val b = Crypto.generateKeyPair()
        return Pairing.derive(a, Crypto.encodePublicKey(b.public)) to
            Pairing.derive(b, Crypto.encodePublicKey(a.public))
    }

    private val sampleFix = Fix.of(10.344009, 77.979989, 20.4f, 1_796_666_861_000, FixSource.FUSED)

    @Test
    fun `both phones derive matching keys and safety code`() {
        val (a, b) = pair()
        assertContentEquals(a.sendKey, b.receiveKey)
        assertContentEquals(a.receiveKey, b.sendKey)
        assertFalse(a.sendKey.contentEquals(a.receiveKey), "each direction must use its own key")
        assertEquals(a.safetyCode, b.safetyCode)
        assertTrue(a.safetyCode.matches(Regex("\\d{3} \\d{3}")))
    }

    @Test
    fun `scanning your own code is rejected`() {
        val a = Crypto.generateKeyPair()
        assertFailsWith<IllegalArgumentException> { Pairing.derive(a, Crypto.encodePublicKey(a.public)) }
    }

    @Test
    fun `pairing offer round trip and garbage rejection`() {
        val offer = PairingOffer(Crypto.encodePublicKey(Crypto.generateKeyPair().public), "+91 98765 43210", "Asha's phone 📱")
        assertEquals(offer, PairingOffer.decode(offer.encode()))
        assertNull(PairingOffer.decode("hello"))
        assertNull(PairingOffer.decode("VL1:AAAA"))
    }

    @Test
    fun `point not on the curve is rejected`() {
        val bad = Crypto.encodePublicKey(Crypto.generateKeyPair().public).copyOf()
        bad[64] = (bad[64] + 1).toByte()
        assertFailsWith<IllegalArgumentException> { Crypto.decodePublicKey(bad) }
    }

    @Test
    fun `every payload type round trips`() {
        val (a, b) = pair()
        val payloads = listOf(
            Payload.Request(1_796_666_861),
            Payload.Response(42, FixStatus.FRESH, sampleFix),
            Payload.Response(43, FixStatus.CACHED, sampleFix.copy(source = FixSource.LAST_KNOWN)),
            Payload.Response(44, FixStatus.NO_PERMISSION, null),
            Payload.Ping(5),
            Payload.Pong(7),
            Payload.Unpair,
        )
        payloads.forEachIndexed { i, p ->
            val sealed = Wire.seal(a.sendKey, i + 1L, p)
            val opened = assertNotNull(Wire.open(b.receiveKey, sealed), "payload $p")
            assertEquals(i + 1L, opened.counter)
            assertEquals(p, opened.payload)
        }
    }

    @Test
    fun `fix keeps about 1 cm precision`() {
        val (a, b) = pair()
        val opened = Wire.open(b.receiveKey, Wire.seal(a.sendKey, 1, Payload.Response(1, FixStatus.FRESH, sampleFix)))!!
        val fix = (opened.payload as Payload.Response).fix!!
        assertEquals(10.344009, fix.latitude, 1e-7)
        assertEquals(77.979989, fix.longitude, 1e-7)
        assertEquals(20, fix.accuracyM)
    }

    @Test
    fun `wrong key, wrong direction and tampering are all rejected`() {
        val (a, b) = pair()
        val (c, _) = pair()
        val sealed = Wire.seal(a.sendKey, 9, Payload.Request(1))
        assertNull(Wire.open(c.receiveKey, sealed), "another pairing's key")
        assertNull(Wire.open(a.receiveKey, sealed), "own message reflected back")
        for (i in sealed.indices) {
            val tampered = sealed.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertNull(Wire.open(b.receiveKey, tampered), "flipped bit in byte $i")
        }
        assertNull(Wire.open(b.receiveKey, sealed.copyOf(sealed.size - 1)), "truncated")
    }

    @Test
    fun `largest message fits one SMS either way`() {
        val (a, _) = pair()
        val biggest = Wire.seal(a.sendKey, Wire.MAX_COUNTER, Payload.Response(Wire.MAX_COUNTER, FixStatus.FRESH, sampleFix))
        assertEquals(43, biggest.size)
        assertTrue(biggest.size <= 133, "data SMS payload limit")
        val text = Wire.toText(biggest)
        assertTrue(text.length <= 160, "single GSM-7 text SMS")
        assertTrue(text.all { it in GSM7_SAFE }, "only GSM-7 basic characters")
        assertContentEquals(biggest, Wire.fromText(text))
    }

    @Test
    fun `ordinary sms is ignored`() {
        assertNull(Wire.fromText("Your OTP is 123456"))
        assertNull(Wire.fromText("VL:not base64!!"))
    }

    @Test
    fun `replay window accepts each counter once and tolerates reordering`() {
        var w = ReplayWindow()
        assertFalse(w.accepts(0))
        for (c in listOf(1L, 3L, 2L, 10L, 5L)) {
            assertTrue(w.accepts(c), "first time $c")
            w = w.record(c)
            assertFalse(w.accepts(c), "replay of $c")
        }
        assertTrue(w.accepts(4), "late but inside window")
        w = w.record(200)
        assertFalse(w.accepts(4), "too old")
        assertFalse(w.accepts(200 - ReplayWindow.SIZE.toLong()))
        assertTrue(w.accepts(200 - ReplayWindow.SIZE + 1L))
    }

    @Test
    fun `hkdf matches RFC 5869 test case 1`() {
        val ikm = ByteArray(22) { 0x0b }
        val salt = (0x00..0x0c).map { it.toByte() }.toByteArray()
        val info = (0xf0..0xf9).map { it.toByte() }.toByteArray()
        val okm = Crypto.hkdf(ikm, salt, info, 42)
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            okm.joinToString("") { "%02x".format(it) },
        )
    }

    companion object {
        private val GSM7_SAFE = ('A'..'Z') + ('a'..'z') + ('0'..'9') + listOf('+', '/', '=', ':')
    }
}
