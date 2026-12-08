package com.afreon.vlocator.core

import android.content.Context
import com.afreon.vlocator.data.ActivityKind
import com.afreon.vlocator.data.AppDatabase
import com.afreon.vlocator.data.Settings
import com.afreon.vlocator.data.log
import com.afreon.vlocator.protocol.FixStatus
import com.afreon.vlocator.protocol.Payload

/** Answers authenticated location requests automatically, within the owner's consent and limits. */
class Responder(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: Settings,
    private val messenger: Messenger,
    private val location: LocationSource,
) {

    /** [promote] turns the running job into a location foreground service (needed for a fresh fix). */
    suspend fun onRequest(inbound: Messenger.Inbound, promote: suspend () -> Boolean) {
        val device = inbound.device
        val request = inbound.payload as Payload.Request
        val now = System.currentTimeMillis()

        // Old requests (SMS stuck in the network) are not answered: the requester has long given up.
        val lateMin = (now / 1000 - request.sentAtSec) / 60
        if (lateMin >= MAX_REQUEST_AGE_MIN) {
            db.log(device, ActivityKind.REQUEST_IGNORED, "Request arrived $lateMin min late and was not answered")
            return
        }

        if (settings.isSharingPaused() || !device.shareWithThem) {
            val why = if (!device.shareWithThem) "sharing with ${device.name} is off" else "all sharing is paused"
            val lastRefusal = db.activity().lastTime(device.id, ActivityKind.REQUEST_REFUSED) ?: 0
            // Tell them once in a while, so a refused requester doesn't keep trying, without spending an SMS each time.
            if (now - lastRefusal > REFUSAL_REPLY_INTERVAL_MS) {
                messenger.send(device, Payload.Response(inbound.counter, FixStatus.SHARING_OFF, null), inbound.transport,
                    replyOnSim = inbound.sim)
            }
            db.log(device, ActivityKind.REQUEST_REFUSED, "Location not shared: $why")
            return
        }

        val answeredLastHour = db.activity().countSince(device.id, ActivityKind.REQUEST_ANSWERED, now - HOUR_MS)
        val lastAnswer = db.activity().lastTime(device.id, ActivityKind.REQUEST_ANSWERED) ?: 0
        if (answeredLastHour >= MAX_PER_HOUR || now - lastAnswer < MIN_INTERVAL_MS) {
            db.log(device, ActivityKind.REQUEST_IGNORED,
                "Too many requests (limit: $MAX_PER_HOUR per hour, one per ${MIN_INTERVAL_MS / 1000} s). Not answered.")
            return
        }

        val promoted = promote()
        val result = location.acquire()
        messenger.send(device, Payload.Response(inbound.counter, result.status, result.fix), inbound.transport,
            replyOnSim = inbound.sim)

        val summary = Describe.sharedSummary(result.status, result.fix)
        db.log(device, ActivityKind.REQUEST_ANSWERED, summary + if (promoted) "" else " (background limits applied)")
        Notifier.sharedLocation(context, device.name, summary)
    }

    companion object {
        const val MAX_REQUEST_AGE_MIN = 15
        const val MAX_PER_HOUR = 12
        const val MIN_INTERVAL_MS = 20_000L
        const val REFUSAL_REPLY_INTERVAL_MS = 10 * 60_000L
        private const val HOUR_MS = 60 * 60_000L
    }
}
