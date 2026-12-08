package com.afreon.vlocator.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import com.afreon.vlocator.core.IncomingWorker
import com.afreon.vlocator.data.Transport
import com.afreon.vlocator.graph
import com.afreon.vlocator.protocol.Wire
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.security.MessageDigest

/**
 * Receives every incoming SMS but only acts on V Locator messages. Ordinary SMS are
 * ignored and never stored or logged. Real work happens in [IncomingWorker], because a
 * receiver only has a few seconds and a location fix can take longer.
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val receivedAt = System.currentTimeMillis()
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return
        val sender = messages[0].originatingAddress ?: return
        val transport: Transport
        val bytes: ByteArray = if (intent.action == Telephony.Sms.Intents.DATA_SMS_RECEIVED_ACTION) {
            transport = Transport.DATA
            messages[0].userData ?: return
        } else {
            transport = Transport.TEXT
            Wire.fromText(messages.joinToString("") { it.messageBody ?: "" }) ?: return
        }
        if (!Wire.looksValid(bytes)) return

        val work = OneTimeWorkRequestBuilder<IncomingWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(IncomingWorker.input(sender, bytes, transport, receivedAt, Sims.fromIntent(intent)))
            .build()
        // Identical duplicates collapse here; replay protection catches the rest.
        WorkManager.getInstance(context).enqueueUniqueWork("in-${digest(bytes)}", ExistingWorkPolicy.KEEP, work)
    }

    private fun digest(b: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(b).take(8).joinToString("") { "%02x".format(it) }
}

/** Carrier "sent" and "delivered" callbacks for outgoing requests. */
class SmsStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val tag = intent.getStringExtra(EXTRA_TAG) ?: return
        val requestId = tag.removePrefix("req:").toLongOrNull() ?: return
        val code = resultCode
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val requester = context.graph.requester
                if (intent.action == ACTION_SENT) {
                    requester.onSendResult(requestId, code == Activity.RESULT_OK, describe(code))
                } else if (code == Activity.RESULT_OK) {
                    requester.onDelivered(requestId)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun describe(code: Int) = when (code) {
        Activity.RESULT_OK -> "sent"
        SmsManager.RESULT_ERROR_NO_SERVICE -> "no mobile service"
        SmsManager.RESULT_ERROR_RADIO_OFF -> "mobile network is off (airplane mode?)"
        SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> "Android's SMS sending limit reached"
        SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED -> "sending to this number is not allowed"
        else -> "carrier error $code"
    }

    companion object {
        const val ACTION_SENT = "com.afreon.vlocator.SMS_SENT"
        const val ACTION_DELIVERED = "com.afreon.vlocator.SMS_DELIVERED"
        const val EXTRA_TAG = "tag"
    }
}
