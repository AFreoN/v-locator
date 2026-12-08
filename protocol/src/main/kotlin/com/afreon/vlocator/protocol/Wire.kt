package com.afreon.vlocator.protocol

import java.nio.ByteBuffer
import java.util.Base64

/**
 * Encrypted message layout (all SMS traffic the app sends):
 *
 *     [header 1][counter 5][AES-256-GCM ciphertext][tag 16]
 *
 * header  = version (high 4 bits) | message type (low 4 bits)
 * counter = per-direction message number, never reused. It forms the GCM nonce, identifies
 *           requests (a response names the request's counter) and drives replay protection.
 * Header and counter are authenticated as associated data.
 *
 * Largest message (a response with a location) is 43 bytes: one data SMS, or one text SMS of
 * 62 characters after Base64.
 */
object Wire {
    const val VERSION = 1
    const val HEADER_SIZE = 6
    const val MAX_COUNTER = (1L shl 40) - 1
    const val TEXT_PREFIX = "VL:"

    data class Opened(val counter: Long, val payload: Payload)

    fun seal(sendKey: ByteArray, counter: Long, payload: Payload): ByteArray {
        require(counter in 1..MAX_COUNTER)
        val header = ByteBuffer.allocate(HEADER_SIZE)
            .put(((VERSION shl 4) or payload.type.code).toByte())
            .putU40(counter)
            .array()
        return header + Crypto.seal(sendKey, nonce(counter), header, PayloadCodec.encode(payload))
    }

    /** Cheap check before trying any keys: is this plausibly one of our messages? */
    fun looksValid(bytes: ByteArray): Boolean =
        bytes.size >= HEADER_SIZE + Crypto.TAG_SIZE &&
            (bytes[0].toInt() ushr 4) and 0x0F == VERSION &&
            MessageType.of(bytes[0].toInt() and 0x0F) != null

    /** Returns null if the message wasn't sealed with this key, was modified, or is malformed. */
    fun open(receiveKey: ByteArray, bytes: ByteArray): Opened? {
        if (!looksValid(bytes)) return null
        val header = bytes.copyOfRange(0, HEADER_SIZE)
        val type = MessageType.of(bytes[0].toInt() and 0x0F) ?: return null
        val counter = ByteBuffer.wrap(header, 1, 5).getU40()
        if (counter < 1) return null
        val plain = Crypto.open(receiveKey, nonce(counter), header, bytes.copyOfRange(HEADER_SIZE, bytes.size))
            ?: return null
        val payload = PayloadCodec.decode(type, plain) ?: return null
        return Opened(counter, payload)
    }

    fun toText(bytes: ByteArray): String = TEXT_PREFIX + Base64.getEncoder().encodeToString(bytes)

    /** Returns null for ordinary SMS, which the app ignores. */
    fun fromText(body: String): ByteArray? {
        val t = body.trim()
        if (!t.startsWith(TEXT_PREFIX)) return null
        return try {
            Base64.getDecoder().decode(t.removePrefix(TEXT_PREFIX))
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    // 7 zero bytes + 5-byte counter. Unique per key because each direction has its own key.
    private fun nonce(counter: Long) =
        ByteBuffer.allocate(Crypto.NONCE_SIZE).apply { position(Crypto.NONCE_SIZE - 5) }.putU40(counter).array()
}

/**
 * Sliding-window replay protection (as in IPsec/DTLS): accepts each counter at most once,
 * tolerates SMS arriving out of order by up to [SIZE] messages, rejects anything older.
 */
data class ReplayWindow(val highest: Long = 0, val bitmap: Long = 0) {

    fun accepts(counter: Long): Boolean = when {
        counter < 1 -> false
        counter > highest -> true
        highest - counter >= SIZE -> false
        else -> bitmap and (1L shl (highest - counter).toInt()) == 0L
    }

    /** Call only after [accepts] returned true and the message authenticated. */
    fun record(counter: Long): ReplayWindow {
        require(accepts(counter))
        return if (counter > highest) {
            val shift = counter - highest
            val shifted = if (shift >= SIZE) 0L else bitmap shl shift.toInt()
            ReplayWindow(counter, shifted or 1L)
        } else {
            copy(bitmap = bitmap or (1L shl (highest - counter).toInt()))
        }
    }

    companion object {
        const val SIZE = 64
    }
}
