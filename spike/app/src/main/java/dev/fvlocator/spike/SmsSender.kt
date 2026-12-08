package dev.fvlocator.spike

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telephony.SmsManager
import kotlin.random.Random

object SmsSender {
    const val ACTION_SENT = "dev.fvlocator.spike.SMS_SENT"
    const val ACTION_DELIVERED = "dev.fvlocator.spike.SMS_DELIVERED"

    fun send(ctx: Context, dest: String, text: String, transport: Protocol.Transport, label: String): Boolean {
        val sm: SmsManager = if (Build.VERSION.SDK_INT >= 31) {
            ctx.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }
        val sent = statusIntent(ctx, ACTION_SENT, label, transport)
        val delivered = statusIntent(ctx, ACTION_DELIVERED, label, transport)
        return try {
            when (transport) {
                Protocol.Transport.TEXT -> sm.sendTextMessage(dest, null, text, sent, delivered)
                Protocol.Transport.DATA -> sm.sendDataMessage(
                    dest, null, Protocol.DATA_PORT, text.toByteArray(Charsets.US_ASCII), sent, delivered
                )
            }
            EventLog.add("SMS OUT [$transport] to $dest (${text.length} chars): $text")
            true
        } catch (e: Exception) {
            EventLog.add("SMS OUT FAILED [$transport] to $dest: ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    private fun statusIntent(ctx: Context, action: String, label: String, transport: Protocol.Transport) =
        PendingIntent.getBroadcast(
            ctx,
            Random.nextInt(),
            Intent(ctx, SmsStatusReceiver::class.java)
                .setAction(action)
                .putExtra("label", label)
                .putExtra("transport", transport.name),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
        )
}

/** Logs the carrier's "sent" and "delivered" callbacks for each outgoing SMS. */
class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val label = intent.getStringExtra("label")
        val transport = intent.getStringExtra("transport")
        val what = if (intent.action == SmsSender.ACTION_SENT) "SENT" else "DELIVERED"
        val result = when (resultCode) {
            Activity.RESULT_OK -> "OK"
            SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "GENERIC_FAILURE"
            SmsManager.RESULT_ERROR_RADIO_OFF -> "RADIO_OFF"
            SmsManager.RESULT_ERROR_NULL_PDU -> "NULL_PDU"
            SmsManager.RESULT_ERROR_NO_SERVICE -> "NO_SERVICE"
            else -> "error code $resultCode"
        }
        EventLog.add("SMS $what [$transport] $label: $result")
    }
}
