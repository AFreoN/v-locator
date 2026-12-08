package dev.fvlocator.spike

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager

class SpikeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        EventLog.init(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Location requests", NotificationManager.IMPORTANCE_LOW)
        )
    }

    companion object {
        const val CHANNEL_ID = "location_requests"
    }
}
