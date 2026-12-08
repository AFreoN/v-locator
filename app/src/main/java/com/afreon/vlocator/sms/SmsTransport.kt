package com.afreon.vlocator.sms

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telephony.SmsManager
import com.afreon.vlocator.data.Transport
import com.afreon.vlocator.protocol.Wire
import kotlin.random.Random

/**
 * Sends already-encrypted messages. Data SMS goes to a private port and never appears in the
 * messaging app; text SMS is the fallback for carriers that drop data SMS.
 */
class SmsTransport(private val context: Context) {

    /** [tag] comes back in [SmsStatusReceiver] with the carrier's sent/delivered results. Throws if sending fails. */
    fun send(destination: String, bytes: ByteArray, transport: Transport, tag: String?) {
        val sent = tag?.let { statusIntent(SmsStatusReceiver.ACTION_SENT, it) }
        val delivered = tag?.let { statusIntent(SmsStatusReceiver.ACTION_DELIVERED, it) }
        when (transport) {
            Transport.DATA -> manager().sendDataMessage(destination, null, DATA_PORT, bytes, sent, delivered)
            Transport.TEXT -> manager().sendTextMessage(destination, null, Wire.toText(bytes), sent, delivered)
        }
    }

    private fun manager(): SmsManager = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(SmsManager::class.java)
    } else {
        @Suppress("DEPRECATION")
        SmsManager.getDefault()
    }

    private fun statusIntent(action: String, tag: String) = PendingIntent.getBroadcast(
        context,
        Random.nextInt(),
        Intent(context, SmsStatusReceiver::class.java).setAction(action).putExtra(SmsStatusReceiver.EXTRA_TAG, tag),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
    )

    companion object {
        const val DATA_PORT: Short = 8901
    }
}
