package com.afreon.vlocator.protocol

import java.nio.ByteBuffer

enum class FixStatus(val code: Int, val hasLocation: Boolean) {
    /** Fresh fix, at most [FRESH_MAX_AGE_SEC] old when sent. */
    FRESH(1, true),
    /** The provider returned a fix, but it was older than expected. */
    STALE(2, true),
    /** No fix in time; the phone's last known location was sent instead. */
    CACHED(3, true),
    NO_FIX(4, false),
    NO_PERMISSION(5, false),
    LOCATION_OFF(6, false),
    /** The owner has turned off sharing with the requester. */
    SHARING_OFF(7, false),
    RATE_LIMITED(8, false);

    companion object {
        const val FRESH_MAX_AGE_SEC = 30
        fun of(code: Int) = entries.firstOrNull { it.code == code }
    }
}

enum class FixSource(val code: Int) {
    FUSED(1), GPS(2), LAST_KNOWN(3), OTHER(4);

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code } ?: OTHER
    }
}

/** A location fix packed into 15 bytes: 1e-7 degree resolution (about 1 cm). */
data class Fix(val latE7: Int, val lonE7: Int, val accuracyM: Int, val timeSec: Long, val source: FixSource) {
    val latitude get() = latE7 / 1e7
    val longitude get() = lonE7 / 1e7

    companion object {
        fun of(lat: Double, lon: Double, accuracyM: Float, timeMs: Long, source: FixSource) = Fix(
            Math.round(lat * 1e7).toInt(),
            Math.round(lon * 1e7).toInt(),
            accuracyM.toInt().coerceIn(0, 65_535),
            timeMs / 1000,
            source,
        )
    }
}

/** Decrypted message contents. */
sealed interface Payload {
    val type: MessageType

    data class Request(val sentAtSec: Long) : Payload {
        override val type get() = MessageType.REQUEST
    }

    data class Response(val requestCounter: Long, val status: FixStatus, val fix: Fix?) : Payload {
        override val type get() = MessageType.RESPONSE
        init {
            require(status.hasLocation == (fix != null)) { "Fix must be present exactly when status has a location" }
        }
    }

    /** Connection test. Answered with [Pong] by any paired phone, even if sharing is off. */
    data class Ping(val sentAtSec: Long) : Payload {
        override val type get() = MessageType.PING
    }

    data class Pong(val pingCounter: Long) : Payload {
        override val type get() = MessageType.PONG
    }

    /** Sent when the other phone removes this pairing. */
    data object Unpair : Payload {
        override val type get() = MessageType.UNPAIR
    }
}

enum class MessageType(val code: Int) {
    REQUEST(1), RESPONSE(2), PING(3), PONG(4), UNPAIR(5);

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code }
    }
}

internal object PayloadCodec {

    fun encode(p: Payload): ByteArray = when (p) {
        is Payload.Request -> ByteBuffer.allocate(4).putU32(p.sentAtSec).array()
        is Payload.Ping -> ByteBuffer.allocate(4).putU32(p.sentAtSec).array()
        is Payload.Pong -> ByteBuffer.allocate(5).putU40(p.pingCounter).array()
        is Payload.Unpair -> ByteArray(0)
        is Payload.Response -> {
            val buf = ByteBuffer.allocate(if (p.fix != null) 21 else 6)
            buf.putU40(p.requestCounter).put(p.status.code.toByte())
            p.fix?.let {
                buf.putInt(it.latE7).putInt(it.lonE7).putShort(it.accuracyM.toShort())
                    .putU32(it.timeSec).put(it.source.code.toByte())
            }
            buf.array()
        }
    }

    fun decode(type: MessageType, bytes: ByteArray): Payload? = try {
        val b = ByteBuffer.wrap(bytes)
        val payload = when (type) {
            MessageType.REQUEST -> Payload.Request(b.getU32())
            MessageType.PING -> Payload.Ping(b.getU32())
            MessageType.PONG -> Payload.Pong(b.getU40())
            MessageType.UNPAIR -> Payload.Unpair
            MessageType.RESPONSE -> {
                val counter = b.getU40()
                val status = FixStatus.of(b.get().toInt() and 0xFF) ?: return null
                val fix = if (status.hasLocation) {
                    Fix(b.getInt(), b.getInt(), b.getShort().toInt() and 0xFFFF, b.getU32(),
                        FixSource.of(b.get().toInt() and 0xFF))
                } else null
                Payload.Response(counter, status, fix)
            }
        }
        if (b.hasRemaining()) null else payload
    } catch (_: Exception) {
        null
    }
}

internal fun ByteBuffer.putU32(v: Long): ByteBuffer = putInt((v and 0xFFFFFFFFL).toInt())
internal fun ByteBuffer.getU32(): Long = getInt().toLong() and 0xFFFFFFFFL
internal fun ByteBuffer.putU40(v: Long): ByteBuffer {
    require(v in 0..Wire.MAX_COUNTER)
    put((v ushr 32).toByte())
    return putInt(v.toInt())
}
internal fun ByteBuffer.getU40(): Long = ((get().toLong() and 0xFF) shl 32) or (getInt().toLong() and 0xFFFFFFFFL)
