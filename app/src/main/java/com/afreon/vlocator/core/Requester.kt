package com.afreon.vlocator.core

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.afreon.vlocator.data.ActivityKind
import com.afreon.vlocator.data.AppDatabase
import com.afreon.vlocator.data.RequestEntity
import com.afreon.vlocator.data.RequestState
import com.afreon.vlocator.data.log
import com.afreon.vlocator.protocol.Payload
import java.util.concurrent.TimeUnit

/** Sends location requests and matches replies to them. */
class Requester(private val context: Context, private val db: AppDatabase, private val messenger: Messenger) {

    sealed interface Start {
        data class Started(val requestId: Long) : Start
        data object AlreadyPending : Start
        data object RateLimited : Start
        data class Failed(val reason: String) : Start
    }

    suspend fun request(deviceId: Long): Start {
        val device = db.devices().get(deviceId) ?: return Start.Failed("Device not found")
        if (device.removedByPeer) return Start.Failed("${device.name} removed this pairing. Pair again to locate them.")
        val now = System.currentTimeMillis()
        val latest = db.requests().latestFor(deviceId)
        if (latest != null && latest.state in PENDING && now - latest.createdAt < TIMEOUT_MS) return Start.AlreadyPending
        if (db.requests().countSince(deviceId, now - 60 * 60_000L) >= MAX_PER_HOUR) return Start.RateLimited

        val id = db.requests().insert(
            RequestEntity(deviceId = deviceId, transport = device.transport, createdAt = now, state = RequestState.SENDING)
        )
        return try {
            val counter = messenger.send(device, Payload.Request(now / 1000), device.transport, tag = "req:$id")
            db.requests().get(id)?.let { db.requests().update(it.copy(counter = counter)) }
            WorkManager.getInstance(context).enqueueUniqueWork(
                "timeout-$id", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<TimeoutWorker>()
                    .setInitialDelay(TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf(TimeoutWorker.KEY_REQUEST_ID to id))
                    .build(),
            )
            Start.Started(id)
        } catch (e: Exception) {
            val reason = if (e is SecurityException) "SMS permission is missing" else (e.message ?: "SMS could not be sent")
            db.requests().get(id)?.let { db.requests().update(it.copy(state = RequestState.FAILED, detail = reason)) }
            Start.Failed(reason)
        }
    }

    suspend fun onSendResult(requestId: Long, ok: Boolean, detail: String) {
        val r = db.requests().get(requestId) ?: return
        if (r.state != RequestState.SENDING) return
        db.requests().update(
            if (ok) r.copy(state = RequestState.AWAITING) else r.copy(state = RequestState.FAILED, detail = "SMS not sent: $detail")
        )
    }

    suspend fun onDelivered(requestId: Long) {
        db.requests().get(requestId)?.let { db.requests().update(it.copy(delivered = true)) }
    }

    suspend fun onTimeout(requestId: Long) {
        val r = db.requests().get(requestId) ?: return
        if (r.state in PENDING) {
            val verified = db.devices().get(r.deviceId)?.lastHeardAt != null
            db.requests().update(r.copy(state = RequestState.TIMED_OUT,
                detail = "No reply within ${TIMEOUT_MS / 60_000} minutes. " + if (verified) {
                    "The phone may be off, out of coverage or restricted."
                } else {
                    "This pairing has never been verified: the phones may have different keys. Remove it on " +
                        "both phones and pair again."
                }))
        }
    }

    suspend fun onResponse(inbound: Messenger.Inbound) {
        val response = inbound.payload as Payload.Response
        val device = inbound.device
        val r = db.requests().byCounter(device.id, response.requestCounter)
        if (r == null) {
            db.log(device, ActivityKind.REQUEST_IGNORED, "Received a reply to a request this phone no longer has")
            return
        }
        if (r.state == RequestState.RECEIVED) return
        val now = System.currentTimeMillis()
        val late = r.state == RequestState.TIMED_OUT
        val fix = response.fix
        db.requests().update(
            r.copy(
                state = RequestState.RECEIVED,
                detail = if (late) "Reply arrived after the request timed out" else null,
                fixStatus = response.status.code,
                latitude = fix?.latitude,
                longitude = fix?.longitude,
                accuracyM = fix?.accuracyM,
                fixTimeMs = fix?.timeSec?.times(1000),
                fixSource = fix?.source?.code,
                receivedAt = now,
            )
        )
        Notifier.locationReceived(context, device.name, Describe.receivedSummary(response.status, fix, now))
    }

    suspend fun ping(deviceId: Long): String {
        val device = db.devices().get(deviceId) ?: return "Device not found"
        return try {
            messenger.send(device, Payload.Ping(System.currentTimeMillis() / 1000))
            db.log(device, ActivityKind.CONNECTION_TEST, "Test message sent by ${device.transport.label}")
            "Test message sent. You'll be notified when ${device.name} answers."
        } catch (e: Exception) {
            "Could not send: ${e.message ?: "SMS error"}"
        }
    }

    suspend fun onPing(inbound: Messenger.Inbound) {
        messenger.send(inbound.device, Payload.Pong(inbound.counter), inbound.transport, replyOnSim = inbound.sim)
        db.log(inbound.device, ActivityKind.CONNECTION_TEST, "Answered a connection test")
    }

    suspend fun onPong(inbound: Messenger.Inbound) {
        db.log(inbound.device, ActivityKind.CONNECTION_TEST, "Connection works: ${inbound.device.name} answered the test")
        Notifier.connectionOk(context, inbound.device.name, inbound.transport.label)
    }

    companion object {
        const val TIMEOUT_MS = 3 * 60_000L
        const val MAX_PER_HOUR = 12
        val PENDING = setOf(RequestState.SENDING, RequestState.AWAITING)
    }
}
