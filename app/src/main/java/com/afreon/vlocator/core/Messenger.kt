package com.afreon.vlocator.core

import androidx.room.withTransaction
import com.afreon.vlocator.data.ActivityKind
import com.afreon.vlocator.data.AppDatabase
import com.afreon.vlocator.data.DeviceEntity
import com.afreon.vlocator.data.KeyVault
import com.afreon.vlocator.data.Transport
import com.afreon.vlocator.data.log
import com.afreon.vlocator.protocol.Payload
import com.afreon.vlocator.protocol.ReplayWindow
import com.afreon.vlocator.protocol.Wire
import com.afreon.vlocator.sms.SmsTransport

/** Encrypts outgoing messages and authenticates incoming ones against the paired devices. */
class Messenger(
    private val db: AppDatabase,
    private val vault: KeyVault,
    private val sms: SmsTransport,
    private val onKeyMismatch: (DeviceEntity) -> Unit = {},
) {

    /** [sim]: subscription ID of the SIM the message arrived on, if Android said. */
    data class Inbound(val device: DeviceEntity, val counter: Long, val payload: Payload, val transport: Transport, val sim: Int? = null)

    /**
     * Returns the message counter. Throws if the SMS could not be handed to the carrier.
     * Sends from the SIM chosen for [device], else from [replyOnSim] (the SIM a request came in on, so a
     * reply leaves from the number the other phone wrote to), else from the default SMS SIM.
     */
    suspend fun send(
        device: DeviceEntity,
        payload: Payload,
        transport: Transport = device.transport,
        tag: String? = null,
        replyOnSim: Int? = null,
    ): Long {
        val counter = db.devices().nextSendCounter(device.id)
        val bytes = Wire.seal(vault.unwrap(device.sendKeyWrapped), counter, payload)
        sms.send(device.phone, bytes, transport, tag, device.simSubscriptionId ?: replyOnSim)
        return counter
    }

    /**
     * Tries the message against every paired device (the sender's number is only a hint: the
     * key decides). Returns null for forged, unknown or replayed messages, which are logged.
     */
    suspend fun receive(sender: String, bytes: ByteArray, transport: Transport, sim: Int? = null): Inbound? {
        if (!Wire.looksValid(bytes)) return null
        val candidates = db.devices().all().sortedByDescending { Phone.same(it.phone, sender) }
        for (device in candidates) {
            val opened = Wire.open(vault.unwrap(device.receiveKeyWrapped), bytes) ?: continue
            val accepted = db.withTransaction {
                val current = db.devices().get(device.id) ?: return@withTransaction false
                val window = ReplayWindow(current.receiveHighest, current.receiveBitmap)
                if (!window.accepts(opened.counter)) return@withTransaction false
                val next = window.record(opened.counter)
                db.devices().updateReceiveWindow(device.id, next.highest, next.bitmap, System.currentTimeMillis())
                true
            }
            if (!accepted) {
                db.log(device, ActivityKind.REPLAY_REJECTED, "Ignored a repeated or outdated message (possible replay)")
                return null
            }
            return Inbound(db.devices().get(device.id) ?: device, opened.counter, opened.payload, transport, sim)
        }
        // Same number as a paired device but the key doesn't fit: almost always a pairing where the
        // two phones scanned codes from different pairing sessions. Say so, instead of failing silently.
        val samePhone = candidates.firstOrNull { Phone.same(it.phone, sender) }
        if (samePhone != null) {
            db.log(samePhone, ActivityKind.UNKNOWN_MESSAGE,
                "A message from ${samePhone.name}'s number couldn't be verified: the two phones have different " +
                    "pairing keys. Remove ${samePhone.name} on both phones and pair again.")
            onKeyMismatch(samePhone)
        } else {
            db.log(null, ActivityKind.UNKNOWN_MESSAGE,
                "Ignored a location message that no paired device could have sent", fallbackName = sender)
        }
        return null
    }
}

object Phone {
    /** Loose match on the last 9 digits ("+91 98765 43210" == "09876543210"). Only used to order key attempts. */
    fun same(a: String, b: String): Boolean {
        val da = a.filter(Char::isDigit)
        val db = b.filter(Char::isDigit)
        if (da.length < 6 || db.length < 6) return false
        val n = minOf(9, da.length, db.length)
        return da.takeLast(n) == db.takeLast(n)
    }
}
