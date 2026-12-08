package dev.fvlocator.spike

import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlin.random.Random

object Notifier {
    const val FOREGROUND_ID = 1

    fun foreground(ctx: Context, text: String): Notification =
        NotificationCompat.Builder(ctx, SpikeApp.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Answering a location request")
            .setContentText(text)
            .setOngoing(true)
            .build()

    /** Visible record of every automatic response or received location. */
    @SuppressLint("MissingPermission")
    fun post(ctx: Context, title: String, text: String) {
        if (!Diagnostics.hasNotifications(ctx)) return
        val n = NotificationCompat.Builder(ctx, SpikeApp.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(Random.nextInt(2, Int.MAX_VALUE), n)
    }
}
