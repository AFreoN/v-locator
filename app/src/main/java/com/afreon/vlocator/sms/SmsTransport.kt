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

    /**
     * [tag] comes back in [SmsStatusReceiver] with the carrier's sent/delivered results. [subscriptionId]
     * picks the SIM on dual-SIM phones; null, or a SIM that's no longer in the phone, means the default
     * SMS SIM. Throws if sending fails.
     */
    fun send(destination: String, bytes: ByteArray, transport: Transport, tag: String?, subscriptionId: Int? = null) {
        val sent = tag?.let { statusIntent(SmsStatusReceiver.ACTION_SENT, it) }
        val delivered = tag?.let { statusIntent(SmsStatusReceiver.ACTION_DELIVERED, it) }
        val manager = manager(subscriptionId?.takeIf { Sims.isActive(context, it) })
        when (transport) {
            Transport.DATA -> manager.sendDataMessage(destination, null, DATA_PORT, bytes, sent, delivered)
            Transport.TEXT -> manager.sendTextMessage(destination, null, Wire.toText(bytes), sent, delivered)
        }
    }

    @Suppress("DEPRECATION")
    private fun manager(subscriptionId: Int?): SmsManager = if (Build.VERSION.SDK_INT >= 31) {
        val default = context.getSystemService(SmsManager::class.java)
        if (subscriptionId != null) default.createForSubscriptionId(subscriptionId) else default
    } else {
        if (subscriptionId != null) SmsManager.getSmsManagerForSubscriptionId(subscriptionId) else SmsManager.getDefault()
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
