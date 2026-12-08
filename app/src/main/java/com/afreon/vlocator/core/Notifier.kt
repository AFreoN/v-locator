package com.afreon.vlocator.core

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.afreon.vlocator.ui.MainActivity
import kotlin.random.Random

/**
 * Every automatic response produces a notification, so location access is never hidden
 * from the phone's owner.
 */
object Notifier {
    const val FOREGROUND_ID = 1
    private const val CH_SHARED = "shared"
    private const val CH_RECEIVED = "received"
    private const val CH_WORK = "work"

    fun createChannels(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(CH_SHARED, "Location shared", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "When a paired device gets your location" },
                NotificationChannel(CH_RECEIVED, "Locations received", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CH_WORK, "Getting location", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "Shown while answering a request" },
            )
        )
    }

    fun foreground(context: Context): Notification =
        NotificationCompat.Builder(context, CH_WORK)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Answering a location request")
            .setOngoing(true)
            .setContentIntent(openApp(context))
            .build()

    fun sharedLocation(context: Context, deviceName: String, detail: String) =
        post(context, CH_SHARED, "$deviceName requested your location", detail)

    fun locationReceived(context: Context, deviceName: String, detail: String) =
        post(context, CH_RECEIVED, "Location from $deviceName", detail)

    fun connectionOk(context: Context, deviceName: String, via: String) =
        post(context, CH_RECEIVED, "Connection to $deviceName works", "Test answered by $via")

    fun pairingMismatch(context: Context, deviceName: String) =
        post(context, CH_SHARED, "Pairing with $deviceName doesn't match",
            "A request from $deviceName couldn't be verified, so it wasn't answered. Remove $deviceName on both " +
                "phones and pair again, scanning each other's current code.")

    fun peerUnpaired(context: Context, deviceName: String) =
        post(context, CH_SHARED, "$deviceName removed the pairing", "You no longer share locations with them.")

    @SuppressLint("MissingPermission")
    private fun post(context: Context, channel: String, title: String, text: String) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        nm.notify(
            Random.nextInt(2, Int.MAX_VALUE),
            NotificationCompat.Builder(context, channel)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )
}
