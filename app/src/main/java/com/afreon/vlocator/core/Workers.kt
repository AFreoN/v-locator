package com.afreon.vlocator.core

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.afreon.vlocator.data.ActivityKind
import com.afreon.vlocator.data.Transport
import com.afreon.vlocator.data.log
import com.afreon.vlocator.graph
import com.afreon.vlocator.protocol.Payload

/** Authenticates one incoming message and acts on it. Started by the SMS receiver. */
class IncomingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val g = applicationContext.graph
        val sender = inputData.getString(KEY_SENDER) ?: return Result.failure()
        val bytes = inputData.getByteArray(KEY_BYTES) ?: return Result.failure()
        val transport = Transport.valueOf(inputData.getString(KEY_TRANSPORT) ?: Transport.DATA.name)
        val sim = inputData.getInt(KEY_SIM, -1).takeIf { it >= 0 }

        // Never retried: a retry could send a second SMS. Failures are logged instead.
        try {
            val inbound = g.messenger.receive(sender, bytes, transport, sim) ?: return Result.success()
            when (inbound.payload) {
                is Payload.Request -> g.responder.onRequest(inbound) { promoteToForeground() }
                is Payload.Response -> g.requester.onResponse(inbound)
                is Payload.Ping -> g.requester.onPing(inbound)
                is Payload.Pong -> g.requester.onPong(inbound)
                is Payload.Unpair -> {
                    g.db.devices().update(inbound.device.copy(removedByPeer = true, shareWithThem = false))
                    g.db.log(inbound.device, ActivityKind.PEER_UNPAIRED,
                        "${inbound.device.name} removed this pairing. Sharing with them is now off.")
                    Notifier.peerUnpaired(applicationContext, inbound.device.name)
                }
            }
        } catch (e: Exception) {
            g.db.log(null, ActivityKind.REQUEST_IGNORED, "Error handling a message: ${e.javaClass.simpleName}: ${e.message}",
                fallbackName = sender)
        }
        return Result.success()
    }

    /** Background jobs only get throttled, cached locations; a location foreground service gets live GPS. */
    private suspend fun promoteToForeground(): Boolean = try {
        setForeground(getForegroundInfo())
        true
    } catch (_: Exception) {
        false
    }

    override suspend fun getForegroundInfo() = ForegroundInfo(
        Notifier.FOREGROUND_ID,
        Notifier.foreground(applicationContext),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
    )

    companion object {
        private const val KEY_SENDER = "sender"
        private const val KEY_BYTES = "bytes"
        private const val KEY_TRANSPORT = "transport"
        private const val KEY_RECEIVED_AT = "received_at"
        private const val KEY_SIM = "sim"

        fun input(sender: String, bytes: ByteArray, transport: Transport, receivedAt: Long, sim: Int?): Data =
            Data.Builder()
                .putInt(KEY_SIM, sim ?: -1)
                .putString(KEY_SENDER, sender)
                .putByteArray(KEY_BYTES, bytes)
                .putString(KEY_TRANSPORT, transport.name)
                .putLong(KEY_RECEIVED_AT, receivedAt)
                .build()
    }
}

/** Marks a request as timed out if no reply arrived. A late reply is still accepted afterwards. */
class TimeoutWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        applicationContext.graph.requester.onTimeout(inputData.getLong(KEY_REQUEST_ID, -1))
        return Result.success()
    }

    companion object {
        const val KEY_REQUEST_ID = "request_id"
    }
}
