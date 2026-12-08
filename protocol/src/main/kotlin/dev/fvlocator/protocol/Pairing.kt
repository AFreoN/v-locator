package dev.fvlocator.protocol

import java.security.KeyPair
import java.util.Base64

/**
 * What one phone shows as a QR code during pairing. Both phones scan each other's code,
 * so each ends up with the other's public key and can derive the same shared keys.
 */
data class PairingOffer(val publicKey: ByteArray, val phone: String, val name: String) {

    fun encode(): String {
        val phoneBytes = phone.toByteArray(Charsets.UTF_8)
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        require(phoneBytes.size <= MAX_FIELD && nameBytes.size <= MAX_FIELD)
        val body = publicKey + byteArrayOf(phoneBytes.size.toByte()) + phoneBytes +
            byteArrayOf(nameBytes.size.toByte()) + nameBytes
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(body)
    }

    override fun equals(other: Any?) =
        other is PairingOffer && publicKey.contentEquals(other.publicKey) && phone == other.phone && name == other.name

    override fun hashCode() = publicKey.contentHashCode() * 31 + phone.hashCode()

    companion object {
        const val PREFIX = "FVL1:"
        const val MAX_FIELD = 64

        /** Returns null for anything that isn't a valid FV Locator pairing code. */
        fun decode(text: String): PairingOffer? = try {
            require(text.startsWith(PREFIX))
            val b = Base64.getUrlDecoder().decode(text.removePrefix(PREFIX))
            var i = 0
            val key = b.copyOfRange(i, i + Crypto.PUBLIC_KEY_SIZE).also { i += Crypto.PUBLIC_KEY_SIZE }
            Crypto.decodePublicKey(key) // validates the point
            val phoneLen = b[i++].toInt() and 0xFF
            val phone = String(b, i, phoneLen, Charsets.UTF_8).also { i += phoneLen }
            val nameLen = b[i++].toInt() and 0xFF
            val name = String(b, i, nameLen, Charsets.UTF_8).also { i += nameLen }
            require(i == b.size && phone.isNotBlank())
            PairingOffer(key, phone, name)
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Keys for one pairing. Each direction has its own key, so the two phones' message counters
 * can never produce the same nonce under the same key.
 */
class PairKeys(val sendKey: ByteArray, val receiveKey: ByteArray, val safetyCode: String)

object Pairing {

    fun derive(own: KeyPair, peerPublicKey: ByteArray): PairKeys {
        val ownPub = Crypto.encodePublicKey(own.public)
        require(!ownPub.contentEquals(peerPublicKey)) { "That is this phone's own pairing code" }
        val shared = Crypto.ecdh(own.private, Crypto.decodePublicKey(peerPublicKey))
        // Order-independent salt so both phones compute the same root key.
        val (first, second) = if (compare(ownPub, peerPublicKey) < 0) ownPub to peerPublicKey else peerPublicKey to ownPub
        val salt = Crypto.sha256(first, second)
        val root = Crypto.hkdf(shared, salt, "fvl/v1/root".toByteArray())
        val send = Crypto.hkdf(root, salt, "fvl/v1/send".toByteArray() + ownPub)
        val receive = Crypto.hkdf(root, salt, "fvl/v1/send".toByteArray() + peerPublicKey)
        val codeBytes = Crypto.hkdf(root, salt, "fvl/v1/code".toByteArray(), 4)
        val code = ((codeBytes.fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xFF) }) % 1_000_000)
            .toString().padStart(6, '0')
        return PairKeys(send, receive, code.chunked(3).joinToString(" "))
    }

    private fun compare(a: ByteArray, b: ByteArray): Int {
        for (i in 0 until minOf(a.size, b.size)) {
            val d = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (d != 0) return d
        }
        return a.size - b.size
    }
}
