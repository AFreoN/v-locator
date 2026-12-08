package dev.fvlocator.spike

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val receivedAt = System.currentTimeMillis()
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return
        val sender = messages[0].originatingAddress ?: return
        val transport = if (intent.action == Telephony.Sms.Intents.DATA_SMS_RECEIVED_ACTION) {
            Protocol.Transport.DATA
        } else {
            Protocol.Transport.TEXT
        }
        val body = when (transport) {
            Protocol.Transport.DATA -> messages[0].userData?.toString(Charsets.US_ASCII) ?: return
            Protocol.Transport.TEXT -> messages.joinToString("") { it.messageBody ?: "" }
        }
        // Ordinary SMS that aren't ours are ignored and never logged.
        when {
            Protocol.isResponse(body) -> onResponse(context, sender, body, transport, receivedAt)
            else -> Protocol.parseRequest(body)?.let { onRequest(context, sender, it, transport, receivedAt) }
        }
    }

    private fun onRequest(
        ctx: Context, sender: String, req: Protocol.Request, transport: Protocol.Transport, receivedAt: Long,
    ) {
        val prefs = Prefs(ctx)
        if (!prefs.autoRespond) {
            EventLog.add("REQUEST ${req.id} from $sender IGNORED: auto-respond is off")
            return
        }
        if (!prefs.isAllowed(sender)) {
            EventLog.add("REQUEST ${req.id} from $sender REJECTED: number not in allow list")
            return
        }
        if (!prefs.firstTimeSeen(sender, req.id)) {
            EventLog.add("REQUEST ${req.id} from $sender IGNORED: duplicate of an earlier request")
            return
        }
        EventLog.add("REQUEST ${req.id} from $sender [$transport, mode ${req.mode}] -> queueing job [${Diagnostics.compact(ctx)}]")
        val work = OneTimeWorkRequestBuilder<LocationWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(LocationWorker.input(sender, req.id, req.mode, transport, receivedAt))
            .build()
        // KEEP drops duplicate deliveries of the same request.
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            "req-${sender.filter(Char::isDigit)}-${req.id}", ExistingWorkPolicy.KEEP, work,
        )
    }

    private fun onResponse(
        ctx: Context, sender: String, body: String, transport: Protocol.Transport, receivedAt: Long,
    ) {
        val id = Protocol.responseId(body)
        val sentAt = id?.let { Prefs(ctx).sentAt(it) }
        val rtt = sentAt?.let { "%.1fs after sending".format((receivedAt - it) / 1000.0) } ?: "unknown request"
        EventLog.add("RESPONSE from $sender [$transport], $rtt: $body")
        Notifier.post(ctx, "Location reply from $sender", "$rtt\n$body")
    }
}
